"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import {
  calculateCompensation, completeCompensationPayout, conflictMessage, decideApplication, EmployeeApiError, errorState, getCompensationCheckItems, getEmployeeIncident,
  queueCompensationPayout,
  getTransactionReviewData, saveCompensationReview,
  type CheckItemLine, type CheckStatus, type CompensationCalculation, type ConfirmedTransaction, type DecisionResponse,
  type IncidentSummary, type TransactionReviewData,
} from "../../employee-service";
import { applicationStatusLabel, compensationClosedStatuses } from "../../incident-data";
import styles from "../../page.module.css";
import { refundReviewHref } from "../../refund-review-routes";
import { maskAccountNumber } from "../account-number";
import { formatOccurredAt, formatWon } from "../damage-review-ui/damage-transactions";
import { ActionLink, InfoCard, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import css from "./compensation-confirm.module.css";

const maxReasonLength = 500;
const statusLabels: Record<CheckStatus, string> = { APPLIES: "해당", NOT_APPLIES: "비해당", NEEDS_CHECK: "확인 필요" };
const referenceStatusLabels: Record<string, string> = { VERIFIED: "확인됨", NEEDS_CHECK: "확인 필요", NO_EVIDENCE: "근거 없음" };
const kindLabels: Record<string, string> = { EXCLUSION: "제외 사유", FAULT: "과실" };
type CompensationDecisionType = "APPROVE" | "REJECT";
const decisionLabels: Record<CompensationDecisionType, string> = { APPROVE: "배상 승인", REJECT: "배상 반려" };
const defaultPublicReasons: Record<CompensationDecisionType, string> = {
  APPROVE: "자율배상 신청을 검토해 배상을 승인했습니다.",
  REJECT: "자율배상 신청 요건을 확인하지 못해 반려했습니다.",
};

type Account = { key: string; bank: string; account: string };

function lineKey({ itemCode, incidentTransactionId }: CheckItemLine) {
  return incidentTransactionId === null ? itemCode : `${itemCode}-${incidentTransactionId}`;
}

// 은행이나 계좌가 없는 거래는 환급 결과를 등록할 수 없어 묶지 않는다.
function groupAccounts(transactions: ConfirmedTransaction[]) {
  const accounts = new Map<string, Account>();
  for (const { counterpartyBank: bank, counterpartyAccount: account } of transactions) {
    if (bank === null || account === null) continue;
    accounts.set(JSON.stringify([bank, account]), { key: JSON.stringify([bank, account]), bank, account });
  }
  return [...accounts.values()];
}

export function CompensationConfirm({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const [incident, setIncident] = useState<IncidentSummary>();
  const [review, setReview] = useState<TransactionReviewData>();
  const [lines, setLines] = useState<CheckItemLine[]>([]);
  const [reloadKey, setReloadKey] = useState(0);
  const [message, setMessage] = useState("");
  // 어떤 작업 중인지 구분해 그 작업의 버튼에만 진행 중 문구를 보인다.
  const [working, setWorking] = useState<"checks" | "calculate" | "decide" | "payout">();
  const busy = working !== undefined;

  const [edits, setEdits] = useState<Record<string, CheckStatus>>({});
  const [checkReason, setCheckReason] = useState("");

  const [rate, setRate] = useState("");
  // 조회 API가 없어 새로고침하면 다시 계산해야 한다.
  const [calculation, setCalculation] = useState<CompensationCalculation>();

  const [decisionType, setDecisionType] = useState<CompensationDecisionType>("APPROVE");
  const [reason, setReason] = useState("");
  const [editedPublicReason, setEditedPublicReason] = useState<string>();
  const [reviewing, setReviewing] = useState(false);
  const [decision, setDecision] = useState<DecisionResponse>();
  // 같은 입력으로 다시 누르면 같은 키를 보내 중복 기록을 막는다.
  const idempotency = useRef<{ signature: string; key: string }>(undefined);

  useEffect(() => {
    const controller = new AbortController();
    (async () => {
      const [loadedIncident, loadedReview] = await Promise.all([
        getEmployeeIncident(incidentId, controller.signal), getTransactionReviewData(incidentId, controller.signal),
      ]);
      const applications = loadedIncident.applications;
      if (!applications) {
        router.replace(`/incidents/status?state=${errorState(new EmployeeApiError(403))}`);
        return;
      }
      const application = applications.find(({ applicationType }) => applicationType === "COMPENSATION");
      const loadedLines = application ? (await getCompensationCheckItems(application.applicationId, controller.signal)).checkItems : [];
      setLines(loadedLines);
      setIncident(loadedIncident);
      setReview(loadedReview);
    })().catch((error: unknown) => {
      if (controller.signal.aborted) return;
      router.replace(`/incidents/status?state=${errorState(error)}`);
    });
    return () => controller.abort();
  }, [incidentId, router, reloadKey]);

  const back = <ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>;
  if (!incident || !review) return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title="자율배상 심사" />
    <p role="status">자율배상 심사 정보를 불러오는 중입니다.</p>
  </main>;

  const application = incident.applications?.find(({ applicationType }) => applicationType === "COMPENSATION");
  if (!application) return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail={<span>{incident.incident.incidentNumber}</span>} title="자율배상 심사" />
    <p>이 사건에는 자율배상 신청이 없습니다.</p>
    <div className={styles.actions}>{back}</div>
  </main>;

  const { confirmedTransactions } = review;
  const closed = compensationClosedStatuses.includes(application.status);
  const locked = application.status !== "REVIEW";
  const baseOf = (line: CheckItemLine) => line.employeeStatus ?? line.suggestedStatus;
  const statusOf = (line: CheckItemLine) => edits[lineKey(line)] ?? baseOf(line);
  const dirty = Object.keys(edits).length > 0;
  const noNeedsCheck = lines.every((line) => statusOf(line) !== "NEEDS_CHECK");
  // complete=true는 백엔드가 결과 존재만 검사해 확인 필요 상태로도 완료시킬 수 있어서, 화면이 막는다.
  const canComplete = lines.length > 0 && noNeedsCheck;
  // 예비심사 완료는 상태를 바꾸지 않으므로(complete=true가 신청 상태를 그대로 둔다) 저장된 결과로 판단한다.
  const preliminaryDone = lines.length > 0 && lines.every(({ employeeStatus }) => employeeStatus !== null && employeeStatus !== "NEEDS_CHECK");
  const checkReady = checkReason.trim() !== "";

  const accounts = groupAccounts(confirmedTransactions);
  const registered = incident.refund ?? [];
  const registeredOf = ({ bank, account }: Account) => registered.find((row) => row.fraudBankCode === bank && row.fraudAccountNumber === account);
  const unregisteredCount = accounts.filter((item) => !registeredOf(item)).length;
  const rateValue = Number(rate);
  const rateValid = rate.trim() !== "" && Number.isFinite(rateValue) && rateValue >= 0 && rateValue <= 100;
  const canCalculate = !locked && preliminaryDone && !dirty && unregisteredCount === 0 && rateValid;

  const publicReason = editedPublicReason ?? defaultPublicReasons[decisionType];
  const decisionReady = reason.trim() !== "" && publicReason.trim() !== ""
    && (decisionType === "REJECT" || (calculation !== undefined && !dirty && calculation.compensationAmount > 0));

  const incidentLines = lines.filter(({ scope }) => scope === "INCIDENT");
  const txGroups = confirmedTransactions
    .map((transaction) => ({ transaction, lines: lines.filter(({ transactionId }) => transactionId === transaction.transactionId) }))
    .filter((group) => group.lines.length > 0);

  function reload() {
    setReloadKey((key) => key + 1);
  }

  function fail(error: unknown) {
    if (error instanceof EmployeeApiError && error.status === 409) {
      setMessage(conflictMessage);
      setReviewing(false);
      setCalculation(undefined);
      reload();
    } else {
      router.replace(`/incidents/status?state=${errorState(error)}`);
    }
  }

  function choose(line: CheckItemLine, status: CheckStatus) {
    setEdits((previous) => {
      const next = { ...previous, [lineKey(line)]: status };
      if (status === baseOf(line)) delete next[lineKey(line)];
      return next;
    });
  }

  async function saveChecks(complete: boolean) {
    if (!incident || !application) return;
    setWorking("checks");
    setMessage("");
    try {
      await saveCompensationReview(application.applicationId, {
        items: lines.map((line) => ({
          itemCode: line.itemCode, incidentTransactionId: line.incidentTransactionId, employeeResult: statusOf(line), reason: checkReason,
        })),
        complete, reason: checkReason, version: incident.version,
      });
      setEdits({});
      // 저장하면 사건 버전이 올라가 이전 계산 결과는 승인에 쓸 수 없다.
      setCalculation(undefined);
      setMessage(complete ? "예비심사를 완료했습니다. 배상액을 계산해 주세요." : "점검 결과를 임시 저장했습니다.");
      reload();
    } catch (error) {
      fail(error);
    } finally {
      setWorking(undefined);
    }
  }

  async function calculate() {
    if (!incident || !application) return;
    setWorking("calculate");
    setMessage("");
    try {
      setCalculation(await calculateCompensation(application.applicationId, { rate: rateValue, version: incident.version }));
      setReviewing(false);
    } catch (error) {
      fail(error);
    } finally {
      setWorking(undefined);
    }
  }

  async function decide() {
    if (!incident || !application) return;
    const calculationId = decisionType === "APPROVE" ? calculation?.calculationId : undefined;
    const signature = JSON.stringify([decisionType, calculationId, reason, publicReason]);
    if (idempotency.current?.signature !== signature) idempotency.current = { signature, key: crypto.randomUUID() };
    setWorking("decide");
    setMessage("");
    try {
      setDecision(await decideApplication(application.applicationId, idempotency.current.key, {
        decisionType: decisionType, calculationId, reason, publicReason, version: incident.version,
      }));
      setMessage(`${decisionLabels[decisionType]} 결정을 저장했습니다.`);
      setReviewing(false);
      reload();
    } catch (error) {
      fail(error);
    } finally {
      setWorking(undefined);
    }
  }

  async function advancePayout() {
    if (!incident || !application) return;
    setWorking("payout");
    setMessage("");
    try {
      if (application.status === "APPROVED") {
        await queueCompensationPayout(application.applicationId, incident.version);
        setMessage("영업점에 지급을 통지했습니다. 지급 결과를 기다립니다.");
      } else if (application.status === "PAYOUT_PENDING") {
        await completeCompensationPayout(application.applicationId, incident.version);
        setMessage("자율배상 절차를 종료했습니다.");
      }
      reload();
    } catch (error) {
      fail(error);
    } finally {
      setWorking(undefined);
    }
  }

  function renderLine(line: CheckItemLine) {
    const key = lineKey(line);
    const name = `점검 ${key}`;
    return <div key={key} className={css.line}>
      <p><span className={css.lineName}>{line.name}</span> <span className={css.meta}>({kindLabels[line.kind] ?? line.kind})</span></p>
      <p className={css.meta}>
        AI 제안: {statusLabels[line.suggestedStatus]}
        {line.answer !== null && <> · 고객 답: {line.answer}</>}
        {line.answerMismatch && <b className={css.mismatch}> · 고객 답과 다름</b>}
      </p>
      {line.references.length > 0 && <ul>{line.references.map((reference, index) => <li key={index}>
        {reference.displayText} ({referenceStatusLabels[reference.status] ?? reference.status})
      </li>)}</ul>}
      <fieldset className={css.choices} disabled={busy || locked}>
        <legend className={css.meta}>담당자 판단</legend>
        {(Object.keys(statusLabels) as CheckStatus[]).map((status) => <label key={status}>
          <input type="radio" name={name} checked={statusOf(line) === status} onChange={() => choose(line, status)} />
          {statusLabels[status]}
        </label>)}
      </fieldset>
    </div>;
  }

  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail={<span>{incident.incident.incidentNumber}</span>} title="자율배상 심사"
      description="점검 항목을 검토하고 배상액을 계산해 자율배상 승인 또는 반려를 결정합니다.">
      <b aria-live="polite">{applicationStatusLabel(application.status)}</b>
    </WorkspaceTitle>
    {message && <p role="status">{message}</p>}
    {application.status === "DRAFT" && <p>자율배상 신청서가 아직 제출되지 않았습니다.</p>}

    <section className={work.panel}>
      <h2>점검 항목</h2>
      <div className={css.summary}>
        <InfoCard label="예비심사" description={preliminaryDone ? "완료됨" : "진행 중"} />
        <InfoCard label="확정 거래" description={`${confirmedTransactions.length}건`} />
      </div>
      {lines.length === 0 ? <p>점검할 항목이 없습니다. 피해 거래 확정을 먼저 해 주세요.</p> : <>
        <div className={css.group}>
          <h3>사건 전체</h3>
          {incidentLines.map(renderLine)}
        </div>
        {txGroups.map(({ transaction, lines: groupLines }) => <div key={transaction.transactionId} className={css.group}>
          <h3>{formatOccurredAt(transaction.occurredAt)} · {transaction.counterpartyBank} {maskAccountNumber(transaction.counterpartyAccount)} · {formatWon(transaction.amount)}</h3>
          {groupLines.map(renderLine)}
        </div>)}
        {!locked && <>
          <label className={css.field}>점검 사유
            <textarea rows={3} maxLength={maxReasonLength} value={checkReason} disabled={busy} onChange={(event) => setCheckReason(event.target.value)} />
            <span className={css.count}>{checkReason.length} / {maxReasonLength}</span>
          </label>
          {!canComplete && <p className={css.note}>확인 필요 항목이 남아 있으면 예비심사를 완료할 수 없습니다.</p>}
          <div className={styles.actions}>
            <button className={styles.button} type="button" disabled={busy || !checkReady} onClick={() => saveChecks(false)}>임시 저장</button>
            <button className={styles.primary} type="button" disabled={busy || !checkReady || !canComplete} onClick={() => saveChecks(true)}>
              {working === "checks" ? "저장하는 중" : "예비심사 완료"}
            </button>
          </div>
        </>}
      </>}
    </section>

    <section className={work.panel}>
      <h2>배상액 계산</h2>
      <p aria-live="polite">환급 결과 등록 {accounts.length - unregisteredCount} / 필요 {accounts.length} 계좌</p>
      <table className={css.list}>
        <thead><tr><th>받은 은행</th><th>받은 계좌</th><th className={css.amount}>등록된 환급액</th></tr></thead>
        <tbody>{accounts.map((item) => {
          const row = registeredOf(item);
          return <tr key={item.key}>
            <td>{item.bank}</td><td>{maskAccountNumber(item.account)}</td>
            <td className={css.amount}>{row ? formatWon(row.refundAmount) : "미등록"}</td>
          </tr>;
        })}</tbody>
      </table>
      {unregisteredCount > 0 && <p className={css.note}>
        환급 결과를 먼저 등록해 주세요. 환급 결과 등록은 피해구제 심사 화면에서 합니다. <ActionLink href={refundReviewHref(incidentId)}>피해구제 심사</ActionLink>
      </p>}
      {!locked && <>
        {(!preliminaryDone || dirty) && <p className={css.note}>점검 결과를 저장하고 예비심사를 완료한 뒤 계산할 수 있습니다.</p>}
        <label className={css.field}>배상비율(%)
          <input type="number" min={0} max={100} step="any" value={rate} disabled={busy} onChange={(event) => { setRate(event.target.value); setCalculation(undefined); }} />
        </label>
        <div className={styles.actions}>
          <button className={styles.primary} type="button" disabled={busy || !canCalculate} onClick={calculate}>
            {working === "calculate" ? "계산하는 중" : "배상액 계산"}
          </button>
        </div>
      </>}
      {calculation && <div className={css.confirmBox}>
        <div className={css.summary}>
          <InfoCard label="배상 대상 금액" description={formatWon(calculation.eligibleAmount)} />
          <InfoCard label="대상 거래 환급금 차감" description={formatWon(calculation.allocatedRefund)} />
          <InfoCard label="배상 기준 금액" description={formatWon(calculation.baseAmount)} />
          <InfoCard label={`배상액 (배상비율 ${calculation.rate}%)`} description={formatWon(calculation.compensationAmount)} />
        </div>
        <table className={css.list}>
          <thead><tr>
            <th>받은 은행</th><th>받은 계좌</th><th className={css.amount}>피해액</th><th className={css.amount}>대상액</th>
            <th className={css.amount}>환급금</th><th className={css.amount}>차감액</th><th className={css.amount}>기준액</th>
          </tr></thead>
          <tbody>{calculation.accountCalculations.map((row) => <tr key={`${row.fraudBankCode}/${row.fraudAccountNumber}`}>
            <td>{row.fraudBankCode}</td><td>{maskAccountNumber(row.fraudAccountNumber)}</td>
            <td className={css.amount}>{formatWon(row.damageAmount)}</td>
            <td className={css.amount}>{formatWon(row.targetAmount)}</td>
            <td className={css.amount}>{formatWon(row.refundAmount)}</td>
            <td className={css.amount}>{formatWon(row.allocatedRefund)}</td>
            <td className={css.amount}>{formatWon(row.baseAmount)}</td>
          </tr>)}</tbody>
        </table>
      </div>}
    </section>

    {!locked && <section className={work.panel}>
      <h2>승인·반려 결정</h2>
      <fieldset className={css.choices} disabled={busy || reviewing}>
        <legend>결정 유형</legend>
        {(Object.keys(decisionLabels) as CompensationDecisionType[]).map((type) => <label key={type}>
          <input type="radio" name="decisionType" checked={decisionType === type}
            disabled={type === "APPROVE" && calculation !== undefined && calculation.compensationAmount <= 0}
            onChange={() => { setDecisionType(type); setEditedPublicReason(undefined); }} />
          {decisionLabels[type]}
        </label>)}
      </fieldset>
      {decisionType === "APPROVE" && !calculation && <p className={css.note}>승인하려면 먼저 배상액을 계산해 주세요.</p>}
      {decisionType === "APPROVE" && calculation && calculation.compensationAmount <= 0 &&
        <p className={css.note}>배상액이 0원이면 배상 승인을 할 수 없습니다. 배상 반려를 선택해 주세요.</p>}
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
        <p>{decisionType === "APPROVE" ? "승인 뒤 영업점 지급 통지, 지급 완료 수신, 절차 종료 순서로 진행합니다." : "반려 결정이 기록되면 자율배상 절차가 종료됩니다."}</p>
        <p>결정 유형: {decisionLabels[decisionType]}</p>
        {decisionType === "APPROVE" && calculation && <p>배상액: {formatWon(calculation.compensationAmount)}</p>}
        <p>판단 사유: {reason}</p>
        <div className={styles.actions}>
          <button className={styles.button} type="button" disabled={busy} onClick={() => setReviewing(false)}>수정</button>
          <button className={styles.primary} type="button" disabled={busy} onClick={decide}>
            {working === "decide" ? "저장하는 중" : decisionType === "APPROVE" ? "배상 승인 확정" : "배상 반려 확정"}
          </button>
        </div>
      </div> : <div className={styles.actions}>
        <button className={styles.primary} type="button" disabled={!decisionReady} onClick={() => setReviewing(true)}>결정 검토</button>
      </div>}
    </section>}

    {closed && <section className={work.panel}>
      <h2>결정 결과</h2>
      <div className={css.summary}>
        <InfoCard label="신청 상태" description={applicationStatusLabel(application.status) ?? application.status} />
        <InfoCard label="사건 상태" description={incident.incident.status === "CLOSED" ? "종결" : "진행 중"} />
        {decision?.compensationAmount != null && <InfoCard label="배상액" description={formatWon(decision.compensationAmount)} />}
      </div>
      {(application.status === "APPROVED" || application.status === "PAYOUT_PENDING") &&
        <div className={styles.actions}>
          <button className={styles.primary} type="button" disabled={busy} onClick={advancePayout}>
            {working === "payout" ? "처리하는 중" : application.status === "APPROVED" ? "영업점에 통지 보내기" : "절차 종료"}
          </button>
        </div>}
    </section>}

    <div className={styles.actions}>{back}</div>
  </main>;
}
