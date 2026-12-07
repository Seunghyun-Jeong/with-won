"use client";

import { useRouter } from "next/navigation";
import { useEffect, useRef, useState, type ReactNode } from "react";
import {
  calculateCompensation, completeRefund, confirmApplicationForm, decideApplication, EmployeeApiError, errorState, getCompensationCheckItems,
  getEmployeeIncident, getTransactionReviewData, notifyRefundBranch, saveCompensationReview,
  type CheckItemLine, type CheckStatus, type CompensationCalculation, type IncidentSummary, type TransactionReviewData,
} from "../../../employee-service";
import { applicationStatusLabel } from "../../../incident-data";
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
  // 환급은 외부 응답 단계가 붙어 단계 수가 절차마다 달라 한 줄에 모두 들어가도록 칸 수를 맞춘다.
  return <div className={css.steps} style={{ gridTemplateColumns: `repeat(${labels.length}, 1fr)` }}>{labels.map((label, index) =>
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

// 금감원 제출 뒤 외부 응답 순서. 뒤 단계일수록 앞 단계를 모두 지난 상태다.
const refundProgressOrder = ["FSS_SUBMITTED", "REFUND_CONFIRMED", "BRANCH_PAID", "REFUNDED"];
// 금감원·영업점 응답을 기다리는 상태. 이때만 서버를 주기적으로 다시 읽는다.
const REFUND_POLL_MS = 2_000;

function reached(status: string, step: string) {
  const index = refundProgressOrder.indexOf(status);
  return index >= 0 && index >= refundProgressOrder.indexOf(step);
}

type ReportLine = { label: string; value: ReactNode };

function RefundReport({ title, recipient, state, lines, children }: {
  title: string; recipient: string; state: string; lines: ReportLine[]; children?: ReactNode;
}) {
  return <section className={css.refundReport} aria-label={title}>
    <header className={css.refundReportHead}>
      <div><p>환급 업무 보고서</p><h3>{title}</h3></div>
      <Badge tone={state === "수신 완료" || state === "제출 완료" ? "green" : "blue"}>{state}</Badge>
    </header>
    <dl className={css.refundReportLines}>
      <div><dt>수신처</dt><dd>{recipient}</dd></div>
      {lines.map(({ label, value }) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}
    </dl>
    {children && <div className={css.refundReportFooter}>{children}</div>}
  </section>;
}

function RefundPanel({ data, review, accounts }: { data: CaseData; review?: TransactionReviewData; accounts: Account[] }) {
  const { incidentId, summary, reloadSummary } = data;
  const application = applicationOf(summary, "REFUND");
  const canEdit = summary.permissions.canEdit;
  const idempotency = useRef<string>(undefined);
  const { busy, message, run, setMessage } = useMutation(data.reload);
  const status = application?.status ?? "";
  const ended = ["REJECTED", "WITHDRAWN"].includes(status);
  const decided = ended || reached(status, "FSS_SUBMITTED");
  const branchNotified = (summary.refundBranchNotified ?? false) || reached(status, "BRANCH_PAID");
  const waiting = status === "FSS_SUBMITTED" || (status === "REFUND_CONFIRMED" && branchNotified);

  // 금감원·영업점 응답은 서버에서 비동기로 오므로(현재 모의 응답 약 5초) 기다리는 동안만 상태를 다시 읽는다.
  useEffect(() => {
    if (!waiting) return;
    const timer = setInterval(reloadSummary, REFUND_POLL_MS);
    return () => clearInterval(timer);
  }, [waiting, reloadSummary]);

  // 영업점 결과가 도착했는데도 이전 "지급 결과를 기다립니다" 안내가 남지 않게 한다.
  useEffect(() => {
    if (status === "BRANCH_PAID" && message?.error) setMessage(undefined);
  }, [status, message, setMessage]);

  if (!application) return <p className={css.note}>이 사건에는 환급 신청이 없습니다.</p>;

  async function notifyBranch() {
    if (await run(async () => {
      for (let attempt = 0; attempt < 2; attempt++) {
        const latest = await getEmployeeIncident(incidentId, new AbortController().signal, []);
        if (applicationOf(latest, "REFUND")?.status !== "REFUND_CONFIRMED" || latest.refundBranchNotified) {
          throw new EmployeeApiError(409);
        }
        try {
          await notifyRefundBranch(incidentId, latest.version);
          return;
        } catch (problem) {
          if (!(problem instanceof EmployeeApiError && problem.status === 409 && attempt === 0)) throw problem;
        }
      }
    }, "영업점에 환급금 지급을 통지했습니다. 지급 결과를 기다립니다.")) {
      reloadSummary();
    }
  }

  async function finishRefund() {
    if (await run(async () => {
      for (let attempt = 0; attempt < 2; attempt++) {
        const latest = await getEmployeeIncident(incidentId, new AbortController().signal, []);
        if (applicationOf(latest, "REFUND")?.status !== "BRANCH_PAID") throw new EmployeeApiError(422);
        try {
          await completeRefund(incidentId, latest.version);
          return;
        } catch (problem) {
          if (!(problem instanceof EmployeeApiError && problem.status === 409 && attempt === 0)) throw problem;
        }
      }
    }, "환급 절차를 종료했습니다.")) {
      reloadSummary();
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

  async function submitToFss() {
    if (!application || !review) return;
    const applicationId = application.applicationId;
    idempotency.current ??= crypto.randomUUID();
    const key = idempotency.current;
    const saved = await run(async () => {
      for (let attempt = 0; attempt < 2; attempt++) {
        const latest = await getEmployeeIncident(incidentId, new AbortController().signal, []);
        const currentApplication = applicationOf(latest, "REFUND");
        if (currentApplication?.applicationId !== applicationId || currentApplication.status !== "REVIEW") {
          throw new EmployeeApiError(422);
        }
        try {
          await decideApplication(applicationId, key, {
            decisionType: "SUBMIT_TO_FSS",
            reason: "확정된 피해 거래와 신청 자료를 검토하여 금융감독원 환급 심사를 요청함",
            publicReason: "피해구제 신청 자료를 금융감독원에 제출했습니다.",
            version: latest.version,
          });
          return;
        } catch (problem) {
          if (!(problem instanceof EmployeeApiError && problem.status === 409 && attempt === 0)) throw problem;
        }
      }
    }, "금감원에 제출했습니다. 환급 결정을 기다립니다.");
    idempotency.current = undefined;
    if (saved) data.reload();
  }

  const totalInflow = accounts.reduce((sum, account) => sum + account.inflow, 0);
  const recordedRefunds = summary.refund ?? [];
  const refundAmountsAvailable = accounts.length > 0 && accounts.every((account) =>
    recordedRefunds.some((result) => accountKey(result) === accountKey(account)));
  const recordedRefundTotal = recordedRefunds.reduce((sum, result) => sum + result.refundAmount, 0);
  const submittedDecision = (summary.decisions ?? []).find((decision) => decision.applicationId === application.applicationId && decision.decisionType === "SUBMIT_TO_FSS");
  const reportBase: ReportLine[] = [
    { label: "사건번호", value: summary.incident.incidentNumber },
    { label: "신청인", value: summary.customerProfile?.name ?? "확인 중" },
    { label: "확정 피해 거래", value: review || summary.damageSummary
      ? `${review?.confirmedTransactions.length ?? summary.damageSummary?.confirmedCount ?? 0}건 · ${won(review?.confirmedDamageAmount ?? summary.damageSummary?.confirmedAmount ?? 0)}`
      : "불러오는 중" },
    { label: "사기이용계좌", value: accounts.length ? accounts.map((account) => `${account.fraudBankCode} ${account.fraudAccountNumber}`).join(" · ") : "확인 중" },
  ];
  const submissionLines: ReportLine[] = [
    ...reportBase,
    { label: "제출 내용", value: "확정 피해 거래 및 피해구제 신청 자료의 환급 심사 요청" },
    { label: "피해금 유입액", value: review ? won(totalInflow) : "불러오는 중" },
  ];
  const receivedLines: ReportLine[] = [
    ...reportBase,
    { label: "제출 일시", value: formatDateTime(submittedDecision?.decidedAt) },
    { label: "결정 내용", value: reached(status, "REFUND_CONFIRMED") ? "환급금 확정 결과 수신" : "금감원 결정 대기 중" },
    { label: "계좌별 환급액", value: refundAmountsAvailable ? won(recordedRefundTotal) : "금액 자료 미수신" },
  ];
  const branchLines: ReportLine[] = [
    ...reportBase,
    { label: "통지 내용", value: "사기이용계좌별 환급금 지급 처리 및 결과 회신 요청" },
    { label: "지급 대상 계좌", value: review ? `${accounts.length}개` : "불러오는 중" },
    { label: "피해금 유입액", value: review ? won(totalInflow) : "불러오는 중" },
  ];
  const paymentLines: ReportLine[] = [
    ...reportBase,
    { label: "지급 결과", value: reached(status, "BRANCH_PAID") ? "영업점 지급 완료 결과 수신" : "영업점 지급 결과 대기 중" },
  ];

  const finished = ended || status === "REFUNDED";
  const fssDone = reached(status, "REFUND_CONFIRMED");
  const paidDone = reached(status, "BRANCH_PAID");

  return <>
    {ended
      ? <Steps labels={["피해 거래 확정", "최종 결정 (반려·철회)", "절차 종료"]} done={[(summary.damageSummary?.confirmedCount ?? 0) > 0, true, true]} />
      : <Steps labels={["피해 거래 확정", "최종 결정 (금감원 제출)", "금감원 환급 결정 수신", "영업점 지급 통지", "영업점 지급 완료 수신", "절차 종료"]}
        done={[(summary.damageSummary?.confirmedCount ?? 0) > 0, decided, fssDone, branchNotified, paidDone, finished]} />}
    <Message message={message} />
    {ended ? <p className={css.note}>환급 절차가 {applicationStatusLabel(status) ?? status}로 끝났습니다.</p>
      : !decided ? <>
        <RefundReport title="금감원 제출 보고서" recipient="금융감독원" state="제출 전" lines={submissionLines}>
          <p>확정된 피해 거래를 근거로 환급 심사를 요청합니다.</p>
          {status === "AWAITING_SUPPLEMENT" && <p>고객의 보완 답변을 기다리는 중입니다.</p>}
          {canEdit && <button type="button" className={css.primary} disabled={busy || !review || accounts.length === 0 || status === "AWAITING_SUPPLEMENT"}
            onClick={() => void submitToFss()}>금감원에 제출</button>}
        </RefundReport>
        {canEdit && <details className={css.refundReject}>
          <summary>환급 반려 처리</summary>
          <DecisionForm busy={busy} disabled={false} options={[{ value: "REJECT", label: "반려" }]} onSubmit={decide} />
        </details>}
      </>
      : status === "FSS_SUBMITTED" ? <RefundReport title="금감원 환급 결정 수신 보고서" recipient="담당 직원" state="수신 대기" lines={receivedLines}>
        <p>금융감독원의 환급 결정 통지를 기다리고 있습니다.</p>
      </RefundReport>
      : status === "REFUND_CONFIRMED" && !branchNotified ? <>
        <RefundReport title="금감원 환급 결정 수신 보고서" recipient="담당 직원" state="수신 완료" lines={receivedLines} />
        <RefundReport title="영업점 지급 통지 보고서" recipient="담당 영업점" state="전송 전" lines={branchLines}>
          <p>금감원 결정에 따라 영업점에 지급 처리를 요청합니다.</p>
          {canEdit && <button type="button" className={css.primary} disabled={busy || !review || accounts.length === 0} onClick={() => void notifyBranch()}>영업점에 통지 보내기</button>}
        </RefundReport>
      </>
      : status === "REFUND_CONFIRMED" ? <RefundReport title="영업점 지급 결과 수신 보고서" recipient="담당 직원" state="수신 대기" lines={paymentLines}>
        <p>영업점의 지급 완료 결과를 기다리고 있습니다.</p>
      </RefundReport>
      : status === "BRANCH_PAID" ? <RefundReport title="영업점 지급 결과 수신 보고서" recipient="담당 직원" state="수신 완료" lines={paymentLines}>
        <p>지급 결과를 확인한 뒤 환급 절차를 종료해 주세요.</p>
        {canEdit && <button type="button" className={css.primary} disabled={busy} onClick={() => void finishRefund()}>절차 종료</button>}
      </RefundReport>
      : status === "REFUNDED" && <RefundReport title="영업점 지급 결과 수신 보고서" recipient="담당 직원" state="수신 완료" lines={paymentLines}>
        <p>담당자가 지급 결과를 확인하여 환급 절차를 종료했습니다.</p>
      </RefundReport>}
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
  const refundStatus = applicationOf(summary, "REFUND")?.status;
  const refundsDone = ["REJECTED", "WITHDRAWN"].includes(refundStatus ?? "")
    || (accounts.length > 0 && accounts.every((account) => registered.has(accountKey(account))));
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
          ? item.references.map((reference, index) => <div key={index}><CheckedText text={reference.text} check={reference} /></div>)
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
    <Steps labels={["신청서 검토·확정", "예비심사", "환급액 자료 확인", "최종 결정"]} done={[formConfirmed, reviewDone, refundsDone, decided]} />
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
        <p>예비심사 완료와 환급액 자료 확인 뒤 서버가 계산합니다 · 직원은 배상비율만 입력</p>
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
        <button type="button" className={css.outline} disabled={busy || (accounts.length > 0 && !refundsDone)} onClick={() => void calculate()}>배상액 계산</button>
      </div>}
      <div className={css.bigAmount}>
        <p>산정 배상액</p>
        <strong>{calculation ? won(calculation.compensationAmount) : "—"}</strong>
        <p>서버 계산 금액 · 직접 수정 불가{!refundsDone && " · 계좌별 환급액 자료를 기다리고 있습니다"}</p>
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
    <PageTitle title="환급·자율배상 심사" description="AI가 정리한 사실과 근거를 활용해 직원이 최종 심사합니다." />
    <section className={css.card}>
      <h2 className={css.sectionTitle}>신청 절차 심사</h2>
      <div className={css.subTabs} role="tablist">
        {(["refund", "compensation"] as const).map((key) => <button key={key} type="button" role="tab" aria-selected={tab === key}
          onClick={() => router.replace(caseSectionHref(incidentId, key), { scroll: false })}>{key === "refund" ? "환급 심사" : "자율배상 심사"}</button>)}
      </div>
      {tab === "refund" ? <RefundPanel key="refund" data={data} review={review} accounts={accounts} />
        : <CompensationPanel key="compensation" data={data} review={review} accounts={accounts} />}
      {tab === "compensation" && decisions.length > 0 && <div className={css.infoBox}>
        <strong>결정 이력</strong>
        {decisions.map((decision) => <p key={decision.decisionId}>
          v{decision.versionNo} · {decision.decisionType} · {formatDateTime(decision.decidedAt)}{decision.amount !== null && ` · ${won(decision.amount)}`} — {decision.reason}
        </p>)}
      </div>}
    </section>
  </>;
}
