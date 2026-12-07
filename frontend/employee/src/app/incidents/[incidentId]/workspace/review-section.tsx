"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import {
  calculateCompensation, confirmApplicationForm, decideApplication, errorState, getCompensationCheckItems,
  getTransactionReviewData, saveCompensationReview, saveRefundResults,
  type CheckItemLine, type CheckStatus, type CompensationCalculation, type IncidentSummary, type TransactionReviewData,
} from "../../../employee-service";
import { CheckedText } from "../../review-ui/checked-text";
import { caseSectionHref } from "./case-sections";
import { applicationOf, Badge, Message, PageTitle, formatDateTime, useMutation, won, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";

type Tab = "refund" | "compensation";
type Account = { fraudBankCode: string; fraudAccountNumber: string; inflow: number };
type StepState = "done" | "current" | "todo";

const terminalStatuses = ["FSS_SUBMITTED", "REJECTED", "WITHDRAWN", "COMPLETED"];
const statusLabels: Record<string, string> = {
  REVIEW: "심사 중", AWAITING_SUPPLEMENT: "보완 대기", FSS_SUBMITTED: "금감원 제출", REJECTED: "반려", WITHDRAWN: "철회", COMPLETED: "배상 완료",
};
const checkLabels: Record<CheckStatus, string> = { APPLIES: "해당", NOT_APPLIES: "비해당", NEEDS_CHECK: "확인 필요" };
const accountKey = (account: { fraudBankCode: string; fraudAccountNumber: string }) => `${account.fraudBankCode}:${account.fraudAccountNumber}`;

// 사기이용계좌는 담당자가 확정한 피해 거래의 수취 계좌다(직원-37).
function accountsOf(review: TransactionReviewData): Account[] {
  const accounts = new Map<string, Account>();
  for (const t of review.confirmedTransactions) {
    if (!t.counterpartyBank || !t.counterpartyAccount) continue;
    const key = `${t.counterpartyBank}:${t.counterpartyAccount}`;
    const current = accounts.get(key) ?? { fraudBankCode: t.counterpartyBank, fraudAccountNumber: t.counterpartyAccount, inflow: 0 };
    accounts.set(key, { ...current, inflow: current.inflow + t.amount });
  }
  return [...accounts.values()];
}

function stepStates(done: boolean[]): StepState[] {
  const current = done.findIndex((value) => !value);
  return done.map((value, index) => value ? "done" : index === current ? "current" : "todo");
}

function Steps({ labels, done }: { labels: string[]; done: boolean[] }) {
  const states = stepStates(done);
  return <div className={css.steps}>{labels.map((label, index) =>
    <div key={label} className={css.step} data-state={states[index]}>
      <b>{states[index] === "done" ? "✓" : String(index + 1).padStart(2, "0")}</b>{label}
    </div>)}</div>;
}

function DecisionForm({ options, disabled, disabledReason, busy, onSubmit }: {
  options: { value: string; label: string; disabled?: boolean }[]; disabled: boolean; disabledReason?: string; busy: boolean;
  onSubmit: (decision: string, reason: string, publicReason: string) => Promise<boolean>;
}) {
  const [decision, setDecision] = useState(options[0].value);
  const [reason, setReason] = useState("");
  const [publicReason, setPublicReason] = useState("");
  const chosen = options.find((option) => option.value === decision);
  const ready = !disabled && !busy && !chosen?.disabled && reason.trim() && publicReason.trim();
  return <>
    <div className={css.checkRow}>{options.map((option) => <label key={option.value}>
      <input type="radio" name="decision" checked={decision === option.value} disabled={disabled || option.disabled} onChange={() => setDecision(option.value)} />{option.label}
    </label>)}</div>
    <div className={css.twoCol}>
      <label className={css.field}>판단 사유 (내부 기록)
        <textarea rows={3} value={reason} disabled={disabled} onChange={(event) => setReason(event.target.value)} /></label>
      <label className={css.field}>고객에게 안내할 사유
        <textarea rows={3} value={publicReason} disabled={disabled} onChange={(event) => setPublicReason(event.target.value)} /></label>
    </div>
    {disabledReason && <p className={css.note}>{disabledReason}</p>}
    <div className={css.actions}>
      <button type="button" className={css.primary} disabled={!ready} onClick={() => void onSubmit(decision, reason.trim(), publicReason.trim())
        .then((saved) => { if (saved) { setReason(""); setPublicReason(""); } })}>최종 결정 등록</button>
    </div>
  </>;
}

function RefundPanel({ data, review, accounts }: { data: CaseData; review?: TransactionReviewData; accounts: Account[] }) {
  const { incidentId, summary } = data;
  const application = applicationOf(summary, "REFUND");
  const canEdit = summary.permissions.canEdit;
  const [drafts, setDrafts] = useState<Record<string, { amount: string; date: string }>>({});
  const idempotency = useRef<string>(undefined);
  const { busy, message, run } = useMutation(data.reload);
  const registered = new Map((summary.refund ?? []).map((result) => [accountKey(result), result]));
  const resultsDone = accounts.length > 0 && accounts.every((account) => registered.has(accountKey(account)));
  const status = application?.status ?? "";
  const decided = terminalStatuses.includes(status);

  if (!application) return <p className={css.note}>이 사건에는 환급 신청이 없습니다.</p>;

  const pending = accounts.filter((account) => !registered.has(accountKey(account)));
  const filled = pending.filter((account) => drafts[accountKey(account)]?.amount.trim() && drafts[accountKey(account)]?.date);

  async function saveResults() {
    const refundResults = filled.map((account) => ({
      fraudBankCode: account.fraudBankCode, fraudAccountNumber: account.fraudAccountNumber,
      refundAmount: Number(drafts[accountKey(account)].amount), noticeDate: drafts[accountKey(account)].date,
    }));
    if (await run(() => saveRefundResults(incidentId, { refundResults, version: summary.version }), `계좌 ${refundResults.length}개의 환급 결과를 등록했습니다.`)) {
      setDrafts({});
      data.reload();
    }
  }

  async function decide(decisionType: string, reason: string, publicReason: string) {
    idempotency.current ??= crypto.randomUUID();
    const key = idempotency.current;
    const saved = await run(() => decideApplication(application!.applicationId, key, {
      decisionType: decisionType as "SUBMIT_TO_FSS" | "REJECT", reason, publicReason, version: summary.version,
    }), decisionType === "REJECT" ? "환급을 반려했습니다." : "금감원 제출로 결정했습니다.");
    idempotency.current = undefined;
    if (saved) data.reload();
    return saved;
  }

  const totalInflow = accounts.reduce((sum, account) => sum + account.inflow, 0);
  const totalRefund = [...registered.values()].reduce((sum, result) => sum + result.refundAmount, 0);

  return <>
    <Steps labels={["피해 거래 확정", "최종 결정 (금감원 제출·반려)", "계좌별 환급 결과 등록", "절차 종료"]}
      done={[(summary.damageSummary?.confirmedCount ?? 0) > 0, decided, resultsDone || ["REJECTED", "WITHDRAWN"].includes(status),
        decided && (resultsDone || ["REJECTED", "WITHDRAWN"].includes(status))]} />
    <Message message={message} />
    <h3 className={css.sectionTitle}>환급 심사 — 사기이용계좌별 환급 결과</h3>
    {!review ? <p role="status">거래 정보를 불러오는 중입니다.</p> : accounts.length === 0
      ? <p className={css.note}>확정된 피해 거래가 없어 등록할 사기이용계좌가 없습니다. <Link href={caseSectionHref(incidentId, "transactions")}>피해 거래 대조</Link>에서 먼저 확정해 주세요.</p>
      : <table className={css.table}>
        <thead><tr><th>사기이용계좌</th><th>지급정지</th><th className={css.right}>피해금 유입액</th><th className={css.right}>환급금</th><th>통지일</th><th>상태</th></tr></thead>
        <tbody>{accounts.map((account) => {
          const key = accountKey(account);
          const result = registered.get(key);
          const draft = drafts[key] ?? { amount: "", date: "" };
          const set = (patch: Partial<typeof draft>) => setDrafts((previous) => ({ ...previous, [key]: { ...draft, ...patch } }));
          return <tr key={key}>
            <th scope="row">{account.fraudBankCode} {account.fraudAccountNumber}</th>
            <td><Badge tone="green">완료</Badge></td>
            <td className={css.right}>{won(account.inflow)}</td>
            <td className={css.right}>{result ? won(result.refundAmount) : canEdit
              ? <input type="number" min={0} max={account.inflow} step={1} aria-label={`${account.fraudAccountNumber} 환급금`} value={draft.amount}
                onChange={(event) => set({ amount: event.target.value })} /> : "—"}</td>
            <td>{result ? result.noticeDate.replaceAll("-", ".") : canEdit
              ? <input type="date" aria-label={`${account.fraudAccountNumber} 통지일`} value={draft.date} onChange={(event) => set({ date: event.target.value })} /> : "—"}</td>
            <td><Badge tone={result ? "green" : "amber"}>{result ? "등록 완료" : "미등록"}</Badge></td>
          </tr>;
        })}</tbody>
        <tfoot><tr><th>합계</th><td /><td className={css.right}>{won(totalInflow)}</td><td className={css.right}>{won(totalRefund)}</td><td /><td>{registered.size} / {accounts.length} 등록</td></tr></tfoot>
      </table>}
    <div className={css.aiCard}>
      <div className={css.aiHead}><h2>ⓘ 환급 결과 안내</h2></div>
      <p>환급금이 0원인 계좌도 등록해야 합니다. 모든 계좌가 등록되면 등록한 환급금이 자율배상 배상액 계산에서 계좌별 비례로 차감됩니다. 환급금은 모의 원장에 입금하지 않습니다.</p>
    </div>
    {canEdit && pending.length > 0 && <div className={css.actions}>
      <button type="button" className={css.primary} disabled={busy || filled.length === 0} onClick={() => void saveResults()}>
        환급 결과 등록{filled.length ? ` · ${filled.length}개 계좌` : ""}</button>
    </div>}
    <h3 className={css.sectionTitle}>환급 최종 결정 <Badge tone={decided ? "green" : "blue"}>{statusLabels[status] ?? status}</Badge></h3>
    {canEdit && <DecisionForm busy={busy} disabled={decided}
      disabledReason={decided ? "이미 끝난 환급 절차입니다." : status === "AWAITING_SUPPLEMENT" ? "보완 요청에 대한 고객 답변을 기다리는 중입니다." : undefined}
      options={[{ value: "SUBMIT_TO_FSS", label: "금감원 제출" }, { value: "REJECT", label: "반려" }]} onSubmit={decide} />}
  </>;
}

function CompensationPanel({ data, review, accounts }: { data: CaseData; review?: TransactionReviewData; accounts: Account[] }) {
  const { summary } = data;
  const router = useRouter();
  const application = applicationOf(summary, "COMPENSATION");
  const canEdit = summary.permissions.canEdit;
  const [items, setItems] = useState<CheckItemLine[]>();
  const [loadError, setLoadError] = useState("");
  const [edits, setEdits] = useState<Record<string, CheckStatus>>({});
  const [reviewReason, setReviewReason] = useState("");
  const [formReason, setFormReason] = useState("");
  const [rate, setRate] = useState(30);
  const [calculation, setCalculation] = useState<CompensationCalculation>();
  const [revision, setRevision] = useState(0);
  const idempotency = useRef<string>(undefined);
  const reloadAll = () => { setRevision((value) => value + 1); data.reload(); };
  const { busy, message, run } = useMutation(reloadAll);
  const applicationId = application?.applicationId;

  useEffect(() => {
    if (applicationId === undefined) return;
    const controller = new AbortController();
    getCompensationCheckItems(applicationId, controller.signal).then((result) => { setItems(result.checkItems); setLoadError(""); })
      .catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        if (errorState(problem) === "session") router.replace("/incidents/status?state=session");
        else setLoadError("자율배상 점검 항목을 불러오지 못했습니다.");
      });
    return () => controller.abort();
  }, [applicationId, revision, router]);

  if (!application) return <p className={css.note}>이 사건에는 자율배상 신청이 없습니다.</p>;

  const status = application.status;
  const decided = terminalStatuses.includes(status);
  const formVersion = (summary.applicationFormVersions ?? []).filter((version) => version.applicationId === application.applicationId)
    .reduce<NonNullable<IncidentSummary["applicationFormVersions"]>[number] | undefined>((latest, version) =>
      !latest || version.versionNo > latest.versionNo ? version : latest, undefined);
  const formConfirmed = formVersion?.versionType === "CONFIRMED";
  const registered = new Set((summary.refund ?? []).map(accountKey));
  const refundsDone = accounts.length > 0 && accounts.every((account) => registered.has(accountKey(account)));
  const keyOf = (item: CheckItemLine) => `${item.itemCode}:${item.incidentTransactionId ?? ""}`;
  const judged = (item: CheckItemLine) => edits[keyOf(item)] ?? item.employeeStatus ?? undefined;
  const reviewDone = !!items && items.length > 0 && items.every((item) => item.employeeStatus !== null);
  const exclusions = items?.filter((item) => item.kind === "EXCLUSION") ?? [];
  const faults = items?.filter((item) => item.kind !== "EXCLUSION") ?? [];

  async function confirmForm() {
    if (!formVersion) return;
    if (await run(() => confirmApplicationForm(application!.applicationId, { formVersionId: formVersion.formVersionId, reason: formReason.trim(), version: summary.version }),
      "자율배상 신청서를 확정했습니다.")) {
      setFormReason("");
      data.reload();
    }
  }

  async function saveReview(complete: boolean) {
    const body = {
      items: (items ?? []).filter((item) => judged(item)).map((item) => ({
        itemCode: item.itemCode, incidentTransactionId: item.incidentTransactionId, employeeResult: judged(item)!, reason: reviewReason.trim(),
      })),
      complete, reason: reviewReason.trim(), version: summary.version,
    };
    if (await run(() => saveCompensationReview(application!.applicationId, body), complete ? "예비심사를 완료했습니다." : "점검 결과를 임시 저장했습니다.")) {
      setEdits({});
      reloadAll();
    }
  }

  async function calculate() {
    await run(async () => setCalculation(await calculateCompensation(application!.applicationId, { rate, version: summary.version })), "서버가 배상액을 계산했습니다.");
  }

  async function decide(decisionType: string, reason: string, publicReason: string) {
    idempotency.current ??= crypto.randomUUID();
    const key = idempotency.current;
    const saved = await run(() => decideApplication(application!.applicationId, key, {
      decisionType: decisionType as "APPROVE" | "REJECT", calculationId: decisionType === "APPROVE" ? calculation?.calculationId : undefined,
      reason, publicReason, version: summary.version,
    }), decisionType === "APPROVE" ? "자율배상을 승인했고 모의 입금을 처리했습니다." : "자율배상을 반려했습니다.");
    idempotency.current = undefined;
    if (saved) data.reload();
    return saved;
  }

  function checkTable(rows: CheckItemLine[], fault: boolean) {
    return <table className={css.table}>
      <thead><tr><th>점검 항목</th><th>{fault ? "AI 추출 사실" : "고객 답변"}</th><th>{fault ? "고객 답변" : "참고 근거"}</th><th>AI 제안</th><th>직원 판단</th></tr></thead>
      <tbody>{rows.length === 0 ? <tr><td colSpan={5} className={css.empty}>해당 항목이 없습니다.</td></tr> : rows.map((item) => {
        const references = item.references.length
          ? item.references.map((reference, index) => <div key={index}><CheckedText text={reference.text} check={reference} incidentId={data.incidentId} /></div>)
          : <span className={css.note}>근거 없음</span>;
        const answer = <>{item.answer ?? "—"}{item.answerMismatch && <> <Badge tone="amber">답과 다름</Badge></>}</>;
        return <tr key={keyOf(item)}>
          <td>{item.name}{item.scope === "TX" && <div className={css.note}>거래 #{item.transactionId}</div>}</td>
          <td>{fault ? references : answer}</td>
          <td>{fault ? answer : references}</td>
          <td><Badge tone={item.suggestedStatus === "APPLIES" ? "red" : item.suggestedStatus === "NOT_APPLIES" ? "gray" : "amber"}>{checkLabels[item.suggestedStatus]}</Badge></td>
          <td><select aria-label={`${item.name} 직원 판단`} value={judged(item) ?? ""} disabled={!canEdit || decided}
            onChange={(event) => setEdits((previous) => ({ ...previous, [keyOf(item)]: event.target.value as CheckStatus }))}>
            <option value="" disabled>미확정</option>
            {(Object.keys(checkLabels) as CheckStatus[]).map((value) => <option key={value} value={value}>{checkLabels[value]}</option>)}
          </select></td>
        </tr>;
      })}</tbody>
    </table>;
  }

  const confirmed = summary.damageSummary?.confirmedAmount ?? review?.confirmedDamageAmount;

  return <>
    <Steps labels={["신청서 검토·확정", "예비심사", "환급 결과 등록", "최종 결정"]} done={[formConfirmed, reviewDone, refundsDone, decided]} />
    <Message message={message} />
    <div className={css.infoBox}>
      <strong>자율배상 신청서 {formVersion ? `v${formVersion.versionNo}` : ""} {formConfirmed ? <Badge tone="green">직원 확정</Badge> : formVersion && <Badge tone="amber">확정 전</Badge>}</strong>
      {!formVersion ? <p>제출된 자율배상 신청서가 없습니다.</p> : formConfirmed ? <p>고객 제출본을 확정했습니다. 신청서 내용은 직원이 고칠 수 없습니다.</p> : canEdit && <div className={css.checkRow} style={{ alignItems: "flex-end" }}>
        <label className={css.field} style={{ flex: 1 }}>확정 사유
          <input value={formReason} onChange={(event) => setFormReason(event.target.value)} placeholder="근거·은행 기록과 대조한 결과" /></label>
        <button type="button" className={css.outline} disabled={busy || !formReason.trim()} onClick={() => void confirmForm()}>신청서 확정</button>
      </div>}
    </div>
    {loadError ? <p role="alert">{loadError}</p> : !items ? <p role="status">점검 항목을 불러오는 중입니다.</p> : <>
      <h3 className={css.sectionTitle}>자율배상 적용 제외 항목</h3>
      {checkTable(exclusions, false)}
      <h3 className={css.sectionTitle}>과실 관련 사실 및 근거</h3>
      {checkTable(faults, true)}
      <p className={css.note}>AI는 사실과 근거를 추출하며 법적 과실 및 배상비율을 결정하지 않습니다.</p>
      {canEdit && !decided && <>
        <label className={css.field}>예비심사 판단 사유
          <input value={reviewReason} onChange={(event) => setReviewReason(event.target.value)} placeholder="점검 결과의 근거를 남겨 주세요." /></label>
        <div className={css.actions}>
          <button type="button" className={css.secondary} disabled={busy || !reviewReason.trim()} onClick={() => void saveReview(false)}>임시 저장</button>
          <button type="button" className={css.primary} disabled={busy || !reviewReason.trim()} onClick={() => void saveReview(true)}>예비심사 완료</button>
        </div>
      </>}
    </>}
    <section className={css.card}>
      <div className={css.cardHead}><div>
        <h2>자율배상 배상액 산정</h2>
        <p>예비심사 완료와 계좌별 환급 결과 등록 뒤 서버가 계산합니다 · 직원은 배상비율만 입력</p>
      </div></div>
      <div className={css.rows}>
        <div><span>확정 피해액</span><b>{confirmed !== undefined ? won(confirmed) : "—"}</b></div>
        <div><span>배상 제외 거래 금액</span><b>{calculation && confirmed !== undefined ? won(confirmed - calculation.eligibleAmount) : "—"}</b></div>
        <div><span>배상 대상 피해액</span><b>{calculation ? won(calculation.eligibleAmount) : "—"}</b></div>
        <div><span>배상 대상 거래에 배분된 환급금</span><b>{calculation ? `− ${won(calculation.allocatedRefund)}` : "—"}</b></div>
        <div className={css.total}><span>배상 기준 금액</span><span>{calculation ? won(calculation.baseAmount) : "—"}</span></div>
        <div><span>직원 입력 배상비율</span><b style={{ color: "var(--blue)" }}>{rate}%</b></div>
      </div>
      <input className={css.slider} type="range" min={0} max={100} step={1} value={rate} disabled={!canEdit || decided}
        aria-label="배상비율" onChange={(event) => { setRate(Number(event.target.value)); setCalculation(undefined); }} />
      <div className={css.rows}><div className={css.note}><span>0%</span><span>50%</span><span>100%</span></div></div>
      {canEdit && !decided && <div className={css.actions}>
        <button type="button" className={css.outline} disabled={busy} onClick={() => void calculate()}>배상액 계산</button>
      </div>}
      <div className={css.bigAmount}>
        <p>산정 배상액</p>
        <strong>{calculation ? won(calculation.compensationAmount) : "—"}</strong>
        <p>서버 계산 금액 · 직접 수정 불가{!refundsDone && " · 환급 결과가 모두 등록되어야 계산할 수 있습니다"}</p>
      </div>
      {calculation && calculation.accountCalculations.length > 0 && <table className={css.table}>
        <thead><tr><th>사기이용계좌</th><th className={css.right}>피해 거래 합</th><th className={css.right}>배상 대상 합</th><th className={css.right}>계좌 환급금</th><th className={css.right}>차감 환급금</th><th className={css.right}>배상 기준</th></tr></thead>
        <tbody>{calculation.accountCalculations.map((account) => <tr key={accountKey(account)}>
          <th scope="row">{account.fraudBankCode} {account.fraudAccountNumber}</th>
          <td className={css.right}>{won(account.damageAmount)}</td><td className={css.right}>{won(account.targetAmount)}</td>
          <td className={css.right}>{won(account.refundAmount)}</td><td className={css.right}>− {won(account.allocatedRefund)}</td>
          <td className={css.right}>{won(account.baseAmount)}</td>
        </tr>)}</tbody>
      </table>}
    </section>
    <h3 className={css.sectionTitle}>자율배상 최종 결정 <Badge tone={decided ? "green" : "blue"}>{statusLabels[status] ?? status}</Badge></h3>
    {canEdit && <DecisionForm busy={busy} disabled={decided}
      disabledReason={decided ? "이미 끝난 자율배상 절차입니다." : !calculation ? "승인하려면 먼저 배상액을 계산해 주세요. 반려는 사유만 있으면 등록할 수 있습니다."
        : calculation.compensationAmount === 0 ? "산정 배상액이 0원이라 승인할 수 없습니다. 반려로 결정해 주세요." : undefined}
      options={[{ value: "APPROVE", label: "승인 (모의 입금)", disabled: !calculation || calculation.compensationAmount === 0 }, { value: "REJECT", label: "반려" }]}
      onSubmit={decide} />}
  </>;
}

export function ReviewSection({ data, tab }: { data: CaseData; tab: Tab }) {
  const router = useRouter();
  const [review, setReview] = useState<TransactionReviewData>();
  const { incidentId, summary } = data;

  useEffect(() => {
    const controller = new AbortController();
    getTransactionReviewData(incidentId, controller.signal).then(setReview).catch(() => undefined);
    return () => controller.abort();
  }, [incidentId, summary.version]);

  const accounts = review ? accountsOf(review) : [];
  const decisions = (summary.decisions ?? []).filter((decision) => decision.applicationId === applicationOf(summary, tab === "refund" ? "REFUND" : "COMPENSATION")?.applicationId);

  return <>
    <PageTitle title="환급·자율배상 심사" core description="AI가 정리한 사실과 근거를 활용해 직원이 최종 심사합니다." />
    <section className={css.card}>
      <h2 className={css.sectionTitle}>신청 절차 심사</h2>
      <div className={css.subTabs} role="tablist">
        {(["refund", "compensation"] as const).map((key) => <button key={key} type="button" role="tab" aria-selected={tab === key}
          onClick={() => router.replace(caseSectionHref(incidentId, key), { scroll: false })}>{key === "refund" ? "환급 심사" : "자율배상 심사"}</button>)}
      </div>
      {tab === "refund" ? <RefundPanel key="refund" data={data} review={review} accounts={accounts} />
        : <CompensationPanel key="compensation" data={data} review={review} accounts={accounts} />}
      {decisions.length > 0 && <div className={css.infoBox}>
        <strong>결정 이력</strong>
        {decisions.map((decision) => <p key={decision.decisionId}>
          v{decision.versionNo} · {decision.decisionType} · {formatDateTime(decision.decidedAt)}{decision.amount !== null && ` · ${won(decision.amount)}`} — {decision.reason}
        </p>)}
      </div>}
    </section>
  </>;
}
