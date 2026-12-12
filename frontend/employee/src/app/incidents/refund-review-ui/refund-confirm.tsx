"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { damageReviewHref } from "../../damage-review-routes";
import {
  completeRefund, conflictMessage, decideApplication, EmployeeApiError, errorState, getEmployeeIncident, getTransactionReviewData, saveRefundResults,
  type ConfirmedTransaction, type IncidentSummary, type RefundDecisionType, type TransactionReviewData,
} from "../../employee-service";
import { applicationStatusLabel, refundAfterSubmissionStatuses, refundClosedStatuses } from "../../incident-data";
import styles from "../../page.module.css";
import { maskAccountNumber } from "../account-number";
import { formatOccurredAt, formatWon } from "../damage-review-ui/damage-transactions";
import { ActionLink, InfoCard, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import css from "./refund-confirm.module.css";

const maxReasonLength = 500;
const decisionLabels: Record<RefundDecisionType, string> = { SUBMIT_TO_FSS: "금감원 제출", REJECT: "환급 반려" };
const defaultPublicReasons: Record<RefundDecisionType, string> = {
  SUBMIT_TO_FSS: "피해구제 신청을 검토해 금융감독원에 제출했습니다.",
  REJECT: "피해구제 신청 요건을 확인하지 못해 환급 신청을 반려했습니다.",
};

type Account = { key: string; bank: string; account: string; damage: number };
type Input = { amount: string; date: string };

function accountKey(bank: string, account: string) {
  return JSON.stringify([bank, account]);
}

// 은행이나 계좌가 없는 거래는 환급 결과를 등록할 수 없어 묶지 않는다.
function groupAccounts(transactions: ConfirmedTransaction[]) {
  const accounts = new Map<string, Account>();
  for (const { counterpartyBank: bank, counterpartyAccount: account, amount } of transactions) {
    if (bank === null || account === null) continue;
    const key = accountKey(bank, account);
    const found = accounts.get(key);
    if (found) found.damage += amount; else accounts.set(key, { key, bank, account, damage: amount });
  }
  return [...accounts.values()];
}

function rowError({ amount, date }: Input, damage: number) {
  if (!amount && !date) return "";
  if (!amount || !date) return "환급액과 통지일을 모두 입력해 주세요.";
  const value = Number(amount);
  if (!/^\d+$/.test(amount) || !Number.isSafeInteger(value) || value > damage) return `환급액은 0원 이상 ${formatWon(damage)} 이하의 정수로 입력해 주세요.`;
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return "통지일을 날짜로 입력해 주세요.";
  return "";
}

export function RefundConfirm({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const [incident, setIncident] = useState<IncidentSummary>();
  const [review, setReview] = useState<TransactionReviewData>();
  const [reloadKey, setReloadKey] = useState(0);
  const [message, setMessage] = useState("");
  const [savedReason, setSavedReason] = useState("");
  const [busy, setBusy] = useState(false);

  const [decisionType, setDecisionType] = useState<RefundDecisionType>("SUBMIT_TO_FSS");
  const [reason, setReason] = useState("");
  const [editedPublicReason, setEditedPublicReason] = useState<string>();
  const [reviewing, setReviewing] = useState(false);
  // 같은 입력으로 다시 누르면 같은 키를 보내 중복 기록을 막는다.
  const idempotency = useRef<{ signature: string; key: string }>(undefined);

  const [inputs, setInputs] = useState<Record<string, Input>>({});
  const [showRowErrors, setShowRowErrors] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    Promise.all([getEmployeeIncident(incidentId, controller.signal), getTransactionReviewData(incidentId, controller.signal)])
      .then(([loadedIncident, loadedReview]) => {
        if (!loadedIncident.applications) {
          router.replace(`/incidents/status?state=${errorState(new EmployeeApiError(403))}`);
          return;
        }
        setIncident(loadedIncident);
        setReview(loadedReview);
      }).catch((error: unknown) => {
        if (controller.signal.aborted) return;
        router.replace(`/incidents/status?state=${errorState(error)}`);
      });
    return () => controller.abort();
  }, [incidentId, router, reloadKey]);

  const back = <ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>;
  if (!incident || !review) return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title="피해구제 심사" />
    <p role="status">환급 심사 정보를 불러오는 중입니다.</p>
  </main>;

  const application = incident.applications?.find(({ applicationType }) => applicationType === "REFUND");
  if (!application) return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail={<span>{incident.incident.incidentNumber}</span>} title="피해구제 심사" />
    <p>이 사건에는 환급 신청이 없습니다.</p>
    <div className={styles.actions}>{back}</div>
  </main>;

  const { confirmedTransactions, confirmedDamageAmount } = review;
  const noConfirmed = confirmedTransactions.length === 0;
  const afterSubmission = refundAfterSubmissionStatuses.includes(application.status);
  const closed = refundClosedStatuses.includes(application.status);
  const canDecide = application.status === "REVIEW";
  const effectiveType = noConfirmed ? "REJECT" : decisionType;
  const publicReason = editedPublicReason ?? defaultPublicReasons[effectiveType];
  const accounts = groupAccounts(confirmedTransactions);
  const registered = incident.refund ?? [];
  const compensationStatus = incident.applications?.find(({ applicationType }) => applicationType === "COMPENSATION")?.status;
  // 영업점 지급 결과를 받은 뒤에도 담당자가 절차를 종료하기 전까지는 환급 결과를 확인할 수 있다.
  const canEditResults = (application.status === "BRANCH_PAID" || application.status === "REFUND_CONFIRMED")
    && !["APPROVED", "PAYOUT_PENDING", "COMPLETED"].includes(compensationStatus ?? "");
  const registeredOf = ({ bank, account }: Account) => registered.find((row) => row.fraudBankCode === bank && row.fraudAccountNumber === account);
  const inputOf = (item: Account): Input => {
    const saved = registeredOf(item);
    return inputs[item.key] ?? (saved ? { amount: String(saved.refundAmount), date: saved.noticeDate } : { amount: "", date: "" });
  };
  const registeredCount = accounts.filter((item) => registeredOf(item)).length;
  const reasonReady = reason.trim() !== "" && publicReason.trim() !== "";

  function reload() {
    setReloadKey((key) => key + 1);
  }

  function fail(error: unknown) {
    if (error instanceof EmployeeApiError && error.status === 409) {
      setMessage(conflictMessage);
      setReviewing(false);
      reload();
    } else {
      router.replace(`/incidents/status?state=${errorState(error)}`);
    }
  }

  async function decide() {
    if (!incident || !application) return;
    const signature = JSON.stringify([effectiveType, reason, publicReason]);
    if (idempotency.current?.signature !== signature) idempotency.current = { signature, key: crypto.randomUUID() };
    setBusy(true);
    setMessage("");
    try {
      await decideApplication(application.applicationId, idempotency.current.key, {
        decisionType: effectiveType, reason, publicReason, version: incident.version,
      });
      setSavedReason(reason);
      setMessage(`${decisionLabels[effectiveType]} 결정을 저장했습니다.`);
      setReviewing(false);
      reload();
    } catch (error) {
      fail(error);
    } finally {
      setBusy(false);
    }
  }

  async function saveResults() {
    if (!incident) return;
    const rows = accounts.map((item) => ({ item, input: inputOf(item) })).filter(({ input }) => input.amount || input.date);
    setShowRowErrors(true);
    if (rows.some(({ item, input }) => rowError(input, item.damage))) return;
    if (!rows.length) {
      setMessage("저장할 환급 결과를 입력해 주세요.");
      return;
    }
    setBusy(true);
    setMessage("");
    try {
      const result = await saveRefundResults(incidentId, {
        refundResults: rows.map(({ item, input }) => ({
          fraudBankCode: item.bank, fraudAccountNumber: item.account, refundAmount: Number(input.amount), noticeDate: input.date,
        })),
        version: incident.version,
      });
      setInputs({});
      setShowRowErrors(false);
      setMessage(result.completed
        ? "모든 계좌의 환급 결과를 등록했습니다. 자율배상 심사를 이어갈 수 있습니다."
        : `환급 결과를 저장했습니다. (등록 ${result.registeredCount} / 필요 ${result.requiredCount} 계좌)`);
      reload();
    } catch (error) {
      fail(error);
    } finally {
      setBusy(false);
    }
  }

  async function finishRefund() {
    if (!incident) return;
    setBusy(true);
    setMessage("");
    try {
      await completeRefund(incidentId, incident.version);
      setMessage("환급 절차를 종료했습니다.");
      reload();
    } catch (error) {
      fail(error);
    } finally {
      setBusy(false);
    }
  }

  function setInput(item: Account, change: Partial<Input>) {
    setInputs((previous) => ({ ...previous, [item.key]: { ...inputOf(item), ...change } }));
  }

  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail={<span>{incident.incident.incidentNumber}</span>} title="피해구제 심사"
      description="피해 거래를 확인하고 환급 신청의 금감원 제출 또는 반려를 결정합니다.">
      <b aria-live="polite">{applicationStatusLabel(application.status)}</b>
    </WorkspaceTitle>
    {message && <p role="status">{message}</p>}
    {savedReason && <p>판단 사유: {savedReason}</p>}

    <section className={work.panel}>
      <h2>확정 피해 거래</h2>
      <div className={css.summary}>
        <InfoCard label="확정 거래" description={`${confirmedTransactions.length}건`} />
        <InfoCard label="확정 피해액 합계" description={formatWon(confirmedDamageAmount)} />
      </div>
      {noConfirmed ? <p>피해 거래 확정을 먼저 해 주세요. <ActionLink href={damageReviewHref(incidentId)}>피해 거래 확정</ActionLink></p>
        : <table className={css.list}>
          <thead><tr><th>일시</th><th>받은 은행</th><th>받은 계좌</th><th className={css.amount}>금액</th></tr></thead>
          <tbody>{confirmedTransactions.map((transaction) => <tr key={transaction.transactionId}>
            <td><time dateTime={transaction.occurredAt}>{formatOccurredAt(transaction.occurredAt)}</time></td>
            <td>{transaction.counterpartyBank}</td>
            <td>{maskAccountNumber(transaction.counterpartyAccount)}</td>
            <td className={css.amount}>{formatWon(transaction.amount)}</td>
          </tr>)}</tbody>
        </table>}
    </section>

    {canDecide && <section className={work.panel}>
      <h2>환급 결정</h2>
      <fieldset className={css.choices} disabled={busy || reviewing}>
        <legend>결정 유형</legend>
        {(Object.keys(decisionLabels) as RefundDecisionType[]).map((type) => <label key={type}>
          <input type="radio" name="decisionType" checked={effectiveType === type}
            disabled={type === "SUBMIT_TO_FSS" && noConfirmed} onChange={() => setDecisionType(type)} />
          {decisionLabels[type]}
        </label>)}
      </fieldset>
      <label className={css.field}>판단 사유
        <textarea rows={4} maxLength={maxReasonLength} value={reason} disabled={busy || reviewing} onChange={(event) => setReason(event.target.value)} />
        <span className={css.count}>{reason.length} / {maxReasonLength}</span>
      </label>
      <label className={css.field}>고객 안내 문구
        <textarea rows={3} maxLength={maxReasonLength} value={publicReason} disabled={busy || reviewing}
          onChange={(event) => setEditedPublicReason(event.target.value)} />
        <span className={css.count}>{publicReason.length} / {maxReasonLength}</span>
      </label>
      {reviewing ? <div className={css.confirmBox}>
        <p>금감원 제출 뒤 계좌별 환급 결과와 실제 환급 여부를 확인합니다.</p>
        <p>결정 유형: {decisionLabels[effectiveType]}</p>
        <p>판단 사유: {reason}</p>
        <div className={styles.actions}>
          <button className={styles.button} type="button" disabled={busy} onClick={() => setReviewing(false)}>수정</button>
          <button className={styles.primary} type="button" disabled={busy} onClick={decide}>
            {busy ? "저장하는 중" : effectiveType === "SUBMIT_TO_FSS" ? "금감원 제출 확정" : "환급 반려 확정"}
          </button>
        </div>
      </div> : <div className={styles.actions}>
        <button className={styles.primary} type="button" disabled={!reasonReady} onClick={() => setReviewing(true)}>결정 검토</button>
      </div>}
    </section>}

    {afterSubmission && <section className={work.panel}>
      <h2>계좌별 환급 결과</h2>
      <p aria-live="polite">등록 {registeredCount} / 필요 {accounts.length} 계좌</p>
      <table className={css.list}>
        <thead><tr><th>받은 은행</th><th>받은 계좌</th><th className={css.amount}>피해액</th><th>환급액(원)</th><th>통지일</th></tr></thead>
        <tbody>{confirmedTransactions.filter(({ counterpartyBank, counterpartyAccount }) => counterpartyBank === null || counterpartyAccount === null)
          .map((transaction) => <tr key={`n${transaction.transactionId}`}>
            <td colSpan={5}>계좌 정보 없음 ({formatWon(transaction.amount)})</td>
          </tr>)}
        {accounts.map((item) => {
          const input = inputOf(item);
          const error = showRowErrors ? rowError(input, item.damage) : "";
          const maskedAccount = maskAccountNumber(item.account);
          const label = `${item.bank} ${maskedAccount}`;
          return <tr key={item.key}>
            <td>{item.bank}</td>
            <td>{maskedAccount}{registeredOf(item) && <b> 등록됨</b>}</td>
            <td className={css.amount}>{formatWon(item.damage)}</td>
            <td><input className={css.input} type="number" min={0} step={1} aria-label={`${label} 환급액`} value={input.amount}
              disabled={busy || !canEditResults} onChange={(event) => setInput(item, { amount: event.target.value })} />
              {error && <p className={css.error} role="alert">{error}</p>}</td>
            <td><input className={css.input} type="date" aria-label={`${label} 통지일`} value={input.date}
              disabled={busy || !canEditResults} onChange={(event) => setInput(item, { date: event.target.value })} /></td>
          </tr>;
        })}</tbody>
      </table>
      <p className={css.note}>환급액과 통지일을 모두 입력한 계좌만 저장합니다.</p>
      <div className={styles.actions}>
        {canEditResults && <button className={styles.primary} type="button" disabled={busy} onClick={saveResults}>
          {busy ? "저장하는 중" : "환급 결과 저장"}
        </button>}
        {application.status === "BRANCH_PAID" &&
          <button className={styles.primary} type="button" disabled={busy} onClick={finishRefund}>절차 종료</button>}
      </div>
    </section>}
    {closed && <p>환급이 반려·철회되어 환급금은 0원으로 봅니다.</p>}

    <div className={styles.actions}>{back}</div>
  </main>;
}
