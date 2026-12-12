"use client";

import { useRouter } from "next/navigation";
import { useEffect, useRef, useState, type ReactNode } from "react";
import {
  calculateCompensation, completeCompensationPayout, completeRefund, conflictMessage, decideApplication, EmployeeApiError, errorState,
  getCompensationCheckItems, getEmployeeIncident, getTransactionReviewData, notifyRefundBranch, queueCompensationPayout, saveCompensationReview,
  type CheckItemLine, type CheckStatus, type CompensationCalculation, type DecisionSummary, type TransactionReviewData,
} from "../../../employee-service";
import { applicationStatusLabel } from "../../../incident-data";
import { maskAccountNumber } from "../../account-number";
import { CheckedText } from "../../review-ui/checked-text";
import { caseSectionHref } from "./case-sections";
import { SimilarRatePanel } from "./similar-rate-panel";
import { applicationOf, Badge, Message, PageTitle, formatDateTime, useMutation, won, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";

type Tab = "refund" | "compensation";
type Account = { fraudBankCode: string; fraudAccountNumber: string; inflow: number };
type StepState = "done" | "current" | "todo";

const checkLabels: Record<CheckStatus, string> = { APPLIES: "해당", NOT_APPLIES: "비해당", NEEDS_CHECK: "확인 필요" };
// 배상비율 막대를 멈춘 뒤 서버 계산을 부르기까지 기다리는 시간. 끄는 중에는 부르지 않으려는 값이다.
const CALC_DELAY_MS = 300;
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

function Steps({ labels, done, selected, onSelect }: {
  labels: string[]; done: boolean[]; selected?: number | null; onSelect?: (index: number) => void;
}) {
  const states = stepStates(done);
  // 환급은 외부 응답 단계가 붙어 단계 수가 절차마다 달라 한 줄에 모두 들어가도록 칸 수를 맞춘다.
  return <div className={css.steps} style={{ gridTemplateColumns: `repeat(${labels.length}, 1fr)` }}>{labels.map((label, index) =>
    states[index] === "done" && onSelect
      ? <button key={label} type="button" className={css.step} data-state="done" data-selected={selected === index}
        aria-pressed={selected === index} onClick={() => onSelect(index)}>
        <b>✓</b>{label}
      </button>
      : <div key={label} className={css.step} data-state={states[index]}>
        <b>{states[index] === "done" ? "✓" : String(index + 1).padStart(2, "0")}</b>{label}
      </div>)}</div>;
}

function HistoryView({ title, children }: { title: string; children: ReactNode }) {
  return <div className={css.historyView}>
    <div className={css.historyViewHead}>
      <strong>{title} 기록</strong>
    </div>
    {children}
  </div>;
}

function ReviewHistory({ decisions }: { decisions: DecisionSummary[] }) {
  return <div className={`${css.infoBox} ${css.reviewHistory}`}>
    <strong>심사 이력</strong>
    <div className={css.historyList}>{decisions.map((decision) => {
      const outcome = decision.decisionType === "REJECT"
        ? { result: "반려", action: "반려" }
        : decision.decisionType === "SUBMIT_TO_FSS"
          ? { result: "금융감독원 제출", action: "제출" }
          : { result: "승인", action: "승인" };
      return <dl key={decision.decisionId} className={css.historyEntry}>
        <div><dt>심사 결과</dt><dd>{outcome.result}</dd></div>
        <div><dt>{outcome.action} 일시</dt><dd>{formatDateTime(decision.decidedAt)}</dd></div>
        <div><dt>{outcome.action} 사유</dt><dd>{decision.reason}</dd></div>
      </dl>;
    })}</div>
  </div>;
}

function DecisionForm({ options, disabled, busy, onSubmit }: {
  options: { value: string; label: string; disabled?: boolean }[]; disabled: boolean; busy: boolean;
  onSubmit: (decision: string, reason: string, publicReason: string) => Promise<boolean>;
}) {
  const [decision, setDecision] = useState(options[0].value);
  const [reason, setReason] = useState("");
  const [publicReason, setPublicReason] = useState("");
  // 고른 선택지가 막히면(예: 배상액 0원이라 승인 불가) 고를 수 있는 첫 선택지로 보여 준다. 다시 열리면 직원이 고른 값으로 돌아간다.
  const selected = options.find((option) => option.value === decision && !option.disabled) ?? options.find((option) => !option.disabled);
  const ready = !disabled && !busy && selected && reason.trim() && publicReason.trim();
  return <>
    <div className={css.formSection}>
      <h3 className={css.subTitle}>판단 결과</h3>
      <div className={css.checkRow}>{options.map((option) => <label key={option.value}>
        <input type="radio" name="decision" checked={selected?.value === option.value} disabled={disabled || option.disabled} onChange={() => setDecision(option.value)} />{option.label}
      </label>)}</div>
    </div>
    {/* 같은 결정의 사유를 두 독자(내부 기록용, 고객 안내용)로 나눠 쓴다는 것이 보이도록 별도 영역으로 묶는다. */}
    <div className={`${css.formSection} ${css.reasonSection}`}>
      <h4 className={css.subTitle}>판단 사유</h4>
      <div className={css.twoCol}>
        <label className={css.field}>내부 기록
          <textarea rows={3} value={reason} disabled={disabled} onChange={(event) => setReason(event.target.value)} /></label>
        <label className={css.field}>고객 안내
          <textarea rows={3} value={publicReason} disabled={disabled} onChange={(event) => setPublicReason(event.target.value)} /></label>
      </div>
    </div>
    <div className={css.actions}>
      <button type="button" className={css.primary} disabled={!ready} onClick={() => selected && void onSubmit(selected.value, reason.trim(), publicReason.trim())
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

// waiting이면 결과가 아직 오지 않은 수신 보고서다. 칸 이름만 흐리게 두고 값은 그리지 않아, 오지 않은 결과를 보고서처럼 보이지 않게 한다.
function RefundReport({ title, recipient, state, lines, kind = "환급 업무 보고서", waiting, children }: {
  title: string; recipient: string; state: string; lines: ReportLine[]; kind?: string; waiting?: string; children?: ReactNode;
}) {
  return <section className={css.refundReport} aria-label={title}>
    <header className={css.refundReportHead}>
      <div><p>{kind}</p><h3>{title}</h3></div>
      <Badge tone={state.endsWith("완료") ? "green" : "blue"}>{state}</Badge>
    </header>
    {waiting ? <div className={css.refundReportWaiting}>
      <dl className={css.refundReportLines} aria-hidden="true">
        <div><dt>수신처</dt><dd /></div>
        {lines.map(({ label }) => <div key={label}><dt>{label}</dt><dd /></div>)}
      </dl>
      <p role="status">{waiting}</p>
    </div>
      : <dl className={css.refundReportLines}>
        <div><dt>수신처</dt><dd>{recipient}</dd></div>
        {lines.map(({ label, value }) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}
      </dl>}
    {children && <div className={css.refundReportFooter}>{children}</div>}
  </section>;
}

function RefundPanel({ data, review, accounts }: { data: CaseData; review?: TransactionReviewData; accounts: Account[] }) {
  const { incidentId, summary, reloadSummary } = data;
  const application = applicationOf(summary, "REFUND");
  const canEdit = summary.permissions.canEdit;
  const status = application?.status ?? "";
  const idempotency = useRef<string>(undefined);
  const { busy, message, run, setMessage } = useMutation(data.reload);
  const [historyStep, setHistoryStep] = useState<number | null>(() =>
    ["REJECTED", "WITHDRAWN"].includes(status) ? 2 : status === "REFUNDED" ? 5 : null);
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
      setHistoryStep(5);
      reloadSummary();
    }
  }

  async function decide(decisionType: string, reason: string, publicReason: string) {
    idempotency.current ??= crypto.randomUUID();
    const key = idempotency.current;
    const saved = await run(() => decideApplication(application!.applicationId, key, {
      decisionType: decisionType as "SUBMIT_TO_FSS" | "REJECT", reason, publicReason, version: summary.version,
    }), decisionType === "REJECT" ? "환급을 반려했습니다." : "금융감독원 제출로 결정했습니다.");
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
    }, "금융감독원에 제출했습니다. 환급 결정을 기다립니다.");
    idempotency.current = undefined;
    if (saved) data.reload();
  }

  const totalInflow = accounts.reduce((sum, account) => sum + account.inflow, 0);
  const recordedRefunds = summary.refund ?? [];
  const refundAmountsAvailable = accounts.length > 0 && accounts.every((account) =>
    recordedRefunds.some((result) => accountKey(result) === accountKey(account)));
  const recordedRefundTotal = recordedRefunds.reduce((sum, result) => sum + result.refundAmount, 0);
  // 모의 금융감독원 결정은 계좌별 확정 피해액의 30%(원 미만 버림)로 고정되어 있다. DB 저장값을 우선 쓰되,
  // 외부에서 DB를 보정해 사건 API에 아직 반영되지 않은 경우에도 결정 수신 뒤에는 같은 정책 금액을 보여 준다.
  const mockRefundTotal = accounts.reduce((sum, account) => sum + Math.floor(account.inflow * 0.3), 0);
  // 환급금은 금융감독원 결정을 받은 뒤에만 보여 준다. 서버는 시연용 모의 환급액(30%)을 제출할 때 미리 저장해 두므로(RefundProgressService.recordMockRefundAmounts)
  // 기록 유무로만 가리면 결정 전에도 금액이 보여 이미 정해진 것으로 읽힌다.
  const decisionReceived = reached(status, "REFUND_CONFIRMED");
  const displayedRefundTotal = !decisionReceived ? undefined
    : refundAmountsAvailable ? recordedRefundTotal : accounts.length > 0 ? mockRefundTotal : undefined;
  const refundAmountText = !decisionReceived ? "금융감독원 결정 전"
    : displayedRefundTotal === undefined ? "금액 자료 미수신" : won(displayedRefundTotal);
  const submittedDecision = (summary.decisions ?? []).find((decision) => decision.applicationId === application.applicationId && decision.decisionType === "SUBMIT_TO_FSS");
  const reportBase: ReportLine[] = [
    { label: "사건번호", value: summary.incident.incidentNumber },
    { label: "신청인", value: summary.customerProfile?.name ?? "확인 중" },
    { label: "확정 피해 거래", value: review || summary.damageSummary
      ? `${review?.confirmedTransactions.length ?? summary.damageSummary?.confirmedCount ?? 0}건 · ${won(review?.confirmedDamageAmount ?? summary.damageSummary?.confirmedAmount ?? 0)}`
      : "불러오는 중" },
    { label: "사기이용계좌", value: accounts.length ? accounts.map((account) => `${account.fraudBankCode} ${maskAccountNumber(account.fraudAccountNumber)}`).join(" · ") : "확인 중" },
  ];
  const submissionLines: ReportLine[] = [
    ...reportBase,
    { label: "제출 내용", value: "확정 피해 거래 및 피해구제 신청 자료의 환급 심사 요청" },
    { label: "피해금 유입액", value: review ? won(totalInflow) : "불러오는 중" },
  ];
  const receivedLines: ReportLine[] = [
    ...reportBase,
    { label: "제출 일시", value: formatDateTime(submittedDecision?.decidedAt) },
    { label: "결정 내용", value: reached(status, "REFUND_CONFIRMED") ? "환급금 확정 결과 수신" : "금융감독원 결정 대기 중" },
    { label: "환급금", value: refundAmountText },
  ];
  const branchLines: ReportLine[] = [
    ...reportBase,
    { label: "통지 내용", value: "사기이용계좌별 환급금 지급 처리 및 결과 회신 요청" },
    { label: "지급 대상 계좌", value: review ? `${accounts.length}개` : "불러오는 중" },
    { label: "환급금", value: refundAmountText },
  ];
  const paymentLines: ReportLine[] = [
    ...reportBase,
    { label: "환급금", value: refundAmountText },
    { label: "지급 결과", value: reached(status, "BRANCH_PAID") ? "영업점 지급 완료 결과 수신" : "영업점 지급 결과 대기 중" },
  ];

  const finished = ended || status === "REFUNDED";
  const fssDone = reached(status, "REFUND_CONFIRMED");
  const paidDone = reached(status, "BRANCH_PAID");
  const refundStepLabels = ended
    ? ["피해 거래 확정", "최종 결정 (반려·철회)", "절차 종료"]
    : ["피해 거래 확정", "금융감독원 제출", "금융감독원 환급 결정 수신", "영업점 지급 통지", "영업점 지급 완료 수신", "절차 종료"];
  const refundStepDone = ended
    ? [(summary.damageSummary?.confirmedCount ?? 0) > 0, true, true]
    : [(summary.damageSummary?.confirmedCount ?? 0) > 0, decided, fssDone, branchNotified, paidDone, finished];
  const refundDecisions = (summary.decisions ?? []).filter((decision) => decision.applicationId === application.applicationId);
  const refundDecision = refundDecisions[0];
  const decisionResult = status === "WITHDRAWN" ? "철회" : refundDecision?.decisionType === "REJECT" ? "반려" : "금융감독원 제출";
  const decisionLines: ReportLine[] = [
    ...reportBase,
    { label: "심사 결과", value: decisionResult },
    { label: "결정 일시", value: formatDateTime(refundDecision?.decidedAt) },
    { label: "판단 사유", value: refundDecision?.reason ?? (status === "WITHDRAWN" ? "고객 철회로 절차 종료" : "확인 중") },
  ];

  function refundHistoryReport(index: number) {
    if (ended) {
      if (index === 0) return <RefundReport title="피해 거래 확정 기록" recipient="담당 직원" state="확정 완료" lines={reportBase} />;
      if (index === 1) return <RefundReport title="환급 최종 결정 기록" recipient="담당 직원" state="처리 완료" lines={decisionLines} />;
      return <ReviewHistory decisions={refundDecisions} />;
    }
    if (index === 0) return <RefundReport title="피해 거래 확정 기록" recipient="담당 직원" state="확정 완료" lines={reportBase} />;
    if (index === 1) return <RefundReport title="금융감독원 제출 보고서" recipient="금융감독원" state="제출 완료" lines={submissionLines} />;
    if (index === 2) return <RefundReport title="금융감독원 환급 결정 수신 보고서" recipient="담당 직원" state="수신 완료" lines={receivedLines} />;
    if (index === 3) return <RefundReport title="영업점 지급 통지 보고서" recipient="담당 영업점" state="전송 완료" lines={branchLines} />;
    if (index === 4) return <RefundReport title="영업점 지급 결과 수신 보고서" recipient="담당 직원" state="수신 완료" lines={paymentLines}>
      {status === "BRANCH_PAID" && <>
        <p>지급 결과를 확인한 뒤 환급 절차를 종료해 주세요.</p>
        {canEdit && <button type="button" className={css.primary} disabled={busy} onClick={() => void finishRefund()}>절차 종료</button>}
      </>}
    </RefundReport>;
    return <ReviewHistory decisions={refundDecisions} />;
  }

  return <>
    <Steps labels={refundStepLabels} done={refundStepDone} selected={historyStep}
      onSelect={(index) => setHistoryStep((current) => current === index ? null : index)} />
    <Message message={message} />
    {historyStep !== null ? <HistoryView title={refundStepLabels[historyStep]}>
      {refundHistoryReport(historyStep)}
    </HistoryView>
      : ended ? <p className={css.note}>환급 절차가 {applicationStatusLabel(status) ?? status}로 끝났습니다.</p>
      : !decided ? <>
        <RefundReport title="금융감독원 제출 보고서" recipient="금융감독원" state="제출 전" lines={submissionLines}>
          <p>확정된 피해 거래를 근거로 환급 심사를 요청합니다.</p>
          {status === "AWAITING_SUPPLEMENT" && <p>고객의 보완 답변을 기다리는 중입니다.</p>}
          {canEdit && <button type="button" className={css.primary} disabled={busy || !review || accounts.length === 0 || status === "AWAITING_SUPPLEMENT"}
            onClick={() => void submitToFss()}>금융감독원에 제출</button>}
        </RefundReport>
        {canEdit && <details className={css.refundReject}>
          <summary>환급 반려 처리</summary>
          <DecisionForm busy={busy} disabled={false} options={[{ value: "REJECT", label: "반려" }]} onSubmit={decide} />
        </details>}
      </>
      : status === "FSS_SUBMITTED" ? <RefundReport title="금융감독원 환급 결정 수신 보고서" recipient="담당 직원" state="수신 대기" lines={receivedLines}
        waiting="금융감독원의 환급 결정을 기다리고 있습니다." />
      : status === "REFUND_CONFIRMED" && !branchNotified ? <>
        <RefundReport title="금융감독원 환급 결정 수신 보고서" recipient="담당 직원" state="수신 완료" lines={receivedLines} />
        <RefundReport title="영업점 지급 통지 보고서" recipient="담당 영업점" state="전송 전" lines={branchLines}>
          <p>금융감독원 결정에 따라 영업점에 지급 처리를 요청합니다.</p>
          {canEdit && <button type="button" className={css.primary} disabled={busy || !review || accounts.length === 0} onClick={() => void notifyBranch()}>영업점에 통지 보내기</button>}
        </RefundReport>
      </>
      : status === "REFUND_CONFIRMED" ? <RefundReport title="영업점 지급 결과 수신 보고서" recipient="담당 직원" state="수신 대기" lines={paymentLines}
        waiting="영업점의 지급 완료 결과를 기다리고 있습니다." />
      : status === "BRANCH_PAID" ? <RefundReport title="영업점 지급 결과 수신 보고서" recipient="담당 직원" state="수신 완료" lines={paymentLines}>
        <p>지급 결과를 확인한 뒤 환급 절차를 종료해 주세요.</p>
        {canEdit && <button type="button" className={css.primary} disabled={busy} onClick={() => void finishRefund()}>절차 종료</button>}
      </RefundReport>
      : status === "REFUNDED" && <RefundReport title="영업점 지급 결과 수신 보고서" recipient="담당 직원" state="수신 완료" lines={paymentLines}>
        <p>담당자가 지급 결과를 확인하여 환급 절차를 종료했습니다.</p>
      </RefundReport>}
  </>;
}

// 자율배상 승인 뒤 단계. 환급처럼 영업점 지급 통지 → 지급 완료 수신(모의 응답) → 절차 종료 순서로 간다.
const compensationAfterApproval = ["APPROVED", "PAYOUT_PENDING", "COMPLETED"];

function CompensationPanel({ data, review, accounts }: { data: CaseData; review?: TransactionReviewData; accounts: Account[] }) {
  const { incidentId, summary, reloadSummary } = data;
  const router = useRouter();
  const application = applicationOf(summary, "COMPENSATION");
  const canEdit = summary.permissions.canEdit;
  const status = application?.status ?? "";
  const [items, setItems] = useState<CheckItemLine[]>();
  const [loadError, setLoadError] = useState("");
  const [edits, setEdits] = useState<Record<string, CheckStatus>>({});
  const [rate, setRate] = useState(30);
  // 서버가 마지막으로 계산해 저장한 결과. 승인은 이 계산 id로 하므로 비율(rate)과 같은 비율로 계산된 것이어야 한다.
  const [calculation, setCalculation] = useState<CompensationCalculation>();
  const [revision, setRevision] = useState(0);
  const [historyStep, setHistoryStep] = useState<number | null>(() =>
    ["REJECTED", "WITHDRAWN"].includes(status) ? 2 : status === "COMPLETED" ? 3 : null);
  const idempotency = useRef<string>(undefined);
  const reloadAll = () => { setRevision((value) => value + 1); data.reload(); };
  const { busy, message, run, setMessage } = useMutation(reloadAll);
  const applicationId = application?.applicationId;
  const ended = ["REJECTED", "WITHDRAWN"].includes(status);
  const approved = compensationAfterApproval.includes(status);
  const notified = status === "PAYOUT_PENDING" || status === "COMPLETED";
  const paid = status === "COMPLETED" || (status === "PAYOUT_PENDING" && (summary.compensationBranchPaid ?? false));
  const waiting = status === "PAYOUT_PENDING" && !paid;

  // 영업점 지급 완료 결과는 서버가 비동기로 보내므로(현재 모의 응답 약 5초) 기다리는 동안만 상태를 다시 읽는다.
  useEffect(() => {
    if (!waiting) return;
    const timer = setInterval(reloadSummary, REFUND_POLL_MS);
    return () => clearInterval(timer);
  }, [waiting, reloadSummary]);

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

  // 신청서 검토 및 심사(1단계)는 결정 전까지만 고칠 수 있다. 승인·반려·철회 뒤에는 읽기 전용이다.
  const decided = ended || approved;
  const registered = new Set((summary.refund ?? []).map(accountKey));
  const refundStatus = applicationOf(summary, "REFUND")?.status;
  const refundsDone = ["REJECTED", "WITHDRAWN"].includes(refundStatus ?? "")
    || (accounts.length > 0 && accounts.every((account) => registered.has(accountKey(account))));
  // 피해 거래(review)를 읽기 전에는 사기이용계좌를 몰라 환급 자료가 다 왔는지 판단할 수 없으니 계산을 부르지 않는다.
  const canCalculate = canEdit && !decided && applicationId !== undefined && review !== undefined && (accounts.length === 0 || refundsDone);

  // 비율을 바꾸고 CALC_DELAY_MS 동안 더 바꾸지 않으면(막대를 놓으면) 서버(EMP-31)가 계산해 저장한다.
  // 끄는 동안 매번 부르면 계산 기록이 비율마다 쌓이므로 멈췄을 때 한 번만 부른다. 늦게 온 옛 비율 응답은 버린다.
  const [calculating, setCalculating] = useState(false);
  const calcRequest = useRef(0);
  useEffect(() => {
    if (!canCalculate) return;
    const request = ++calcRequest.current;
    const timer = setTimeout(() => {
      setCalculating(true);
      calculateCompensation(applicationId, { rate, version: summary.version }).then((result) => {
        if (request === calcRequest.current) setCalculation(result);
      }).catch((problem: unknown) => {
        if (request !== calcRequest.current) return;
        if (problem instanceof EmployeeApiError && problem.status === 409) {
          setMessage({ text: conflictMessage, error: true });
          reloadAll();
        } else if (errorState(problem) === "session") router.replace("/incidents/status?state=session");
        else setMessage({ text: "배상액을 계산하지 못했습니다. 잠시 뒤 배상비율을 다시 움직여 주세요.", error: true });
      }).finally(() => { if (request === calcRequest.current) setCalculating(false); });
    }, CALC_DELAY_MS);
    return () => clearTimeout(timer);
    // reloadAll, setMessage는 렌더마다 새로 만들어져 넣으면 계산이 반복된다. 계산 입력은 비율, 사건 version, 계산 가능 여부뿐이다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [canCalculate, applicationId, rate, summary.version]);

  if (!application) return <p className={css.note}>이 사건에는 자율배상 신청이 없습니다.</p>;

  const keyOf = (item: CheckItemLine) => `${item.itemCode}:${item.incidentTransactionId ?? ""}`;
  // 아직 저장한 판단이 없으면 AI 제안을 초기값으로 보여 준다. 직원은 다른 항목만 바꾸면 된다.
  const judged = (item: CheckItemLine) => edits[keyOf(item)] ?? item.employeeStatus ?? item.suggestedStatus;
  const exclusions = items?.filter((item) => item.kind === "EXCLUSION") ?? [];
  const faults = items?.filter((item) => item.kind !== "EXCLUSION") ?? [];
  // 화면에 보이는 판단과 서버에 저장된 판단이 다른 항목. AI 제안을 그대로 둔 항목도 여기 들어가 처음 저장된다.
  const changedChecks = (items ?? []).filter((item) => judged(item) !== item.employeeStatus);

  // 배상액 계산에는 저장한 적용 제외 항목의 "해당"만 반영된다(12-09 결정). 해당이면 그 거래(사건 범위 항목이면 모든 거래)가 배상 대상에서 빠진다.
  // 화면에만 보이는 AI 제안과 과실 항목은 계산에 영향이 없고, 과실은 담당자가 배상비율로 반영한다.
  // 저장하면 사건 version이 올라가고 계산 효과가 summary.version을 보므로 계산이 다시 불린다.
  async function saveChecks() {
    const saved = await run(() => saveCompensationReview(application!.applicationId, {
      items: changedChecks.map((item) => ({ itemCode: item.itemCode, incidentTransactionId: item.incidentTransactionId, employeeResult: judged(item) })),
      complete: false, version: summary.version,
    }), "점검 결과를 저장했습니다.");
    // 저장하면 사건 version이 올라가므로 항목과 사건 요약을 다시 읽어야 다음 계산·결정이 409로 막히지 않는다.
    if (saved) {
      setEdits({});
      reloadAll();
    }
  }

  // 막대를 끄는 동안은 서버 응답을 기다리지 않고 마지막 서버 계산의 배상 기준 금액으로 바로 보여 준다.
  // 서버 식(CompensationCalculationService: 기준 금액 x 비율 / 100, 원 미만 버림)의 미리보기 사본이고, 막대를 놓으면 서버 값으로 바뀐다.
  // 기준 금액과 비율이 정수라 곱한 값도 정수여서 나눗셈 한 번의 버림만 있다.
  const previewAmount = calculation ? Math.floor(calculation.baseAmount * rate / 100) : undefined;
  // 화면 비율로 서버가 계산을 끝냈을 때만 승인할 수 있다. 그 전에 승인하면 다른 비율의 계산이 저장된다.
  const confirmedCalculation = calculation && calculation.rate === rate && !calculating ? calculation : undefined;

  async function decide(decisionType: string, reason: string, publicReason: string) {
    idempotency.current ??= crypto.randomUUID();
    const key = idempotency.current;
    const saved = await run(() => decideApplication(application!.applicationId, key, {
      decisionType: decisionType as "APPROVE" | "REJECT", calculationId: decisionType === "APPROVE" ? confirmedCalculation?.calculationId : undefined,
      reason, publicReason, version: summary.version,
    }), decisionType === "APPROVE" ? "자율배상을 승인했습니다." : "자율배상을 반려했습니다.");
    idempotency.current = undefined;
    if (saved) data.reload();
    return saved;
  }

  // 화면을 연 사이 사건 version이 바뀌었을 수 있어 최신 상태를 다시 읽고, 409면 한 번만 다시 시도한다(환급 통지와 같다).
  async function advance(expected: string, action: (version: number) => Promise<unknown>) {
    for (let attempt = 0; attempt < 2; attempt++) {
      const latest = await getEmployeeIncident(incidentId, new AbortController().signal, []);
      if (applicationOf(latest, "COMPENSATION")?.status !== expected) throw new EmployeeApiError(409);
      try {
        await action(latest.version);
        return;
      } catch (problem) {
        if (!(problem instanceof EmployeeApiError && problem.status === 409 && attempt === 0)) throw problem;
      }
    }
  }

  async function notifyBranch() {
    if (await run(() => advance("APPROVED", (version) => queueCompensationPayout(application!.applicationId, version)),
      "영업점에 자율배상금 지급을 통지했습니다. 지급 결과를 기다립니다.")) reloadSummary();
  }

  async function finishCompensation() {
    if (await run(() => advance("PAYOUT_PENDING", (version) => completeCompensationPayout(application!.applicationId, version)),
      "자율배상 절차를 종료했습니다.")) {
      setHistoryStep(3);
      reloadSummary();
    }
  }

  function checkTable(rows: CheckItemLine[]) {
    // 제외 항목 표와 과실 표가 위아래로 붙어 있어 같은 칸 너비를 고정해 열을 맞춘다.
    return <table className={`${css.table} ${css.checkTable}`}>
      {/* 문진 없이 심사하므로 고객 답변 칸은 두지 않는다. 근거는 AI가 서류에서 찾은 원문 인용이다. */}
      <colgroup><col style={{ width: "34%" }} /><col /><col style={{ width: 120 }} /><col style={{ width: 150 }} /></colgroup>
      <thead><tr><th>점검 항목</th><th>참고 근거</th><th>AI 제안</th><th>직원 판단</th></tr></thead>
      <tbody>{rows.length === 0 ? <tr><td colSpan={4} className={css.empty}>해당 항목이 없습니다.</td></tr> : rows.map((item) => {
        const references = item.references.length
          ? item.references.map((reference, index) => <div key={index}><CheckedText text={reference.displayText} check={reference} incidentId={incidentId} /></div>)
          : "—";
        return <tr key={keyOf(item)}>
          <td>{item.name}{item.scope === "TX" && <div className={css.note}>거래 #{item.transactionId}</div>}</td>
          <td>{references}</td>
          <td><Badge tone={item.suggestedStatus === "APPLIES" ? "red" : item.suggestedStatus === "NOT_APPLIES" ? "gray" : "amber"}>{checkLabels[item.suggestedStatus]}</Badge></td>
          <td><select aria-label={`${item.name} 직원 판단`} value={judged(item)} disabled={!canEdit || decided}
            onChange={(event) => setEdits((previous) => ({ ...previous, [keyOf(item)]: event.target.value as CheckStatus }))}>
            {(Object.keys(checkLabels) as CheckStatus[]).map((value) => <option key={value} value={value}>{checkLabels[value]}</option>)}
          </select></td>
        </tr>;
      })}</tbody>
    </table>;
  }

  const confirmed = summary.damageSummary?.confirmedAmount ?? review?.confirmedDamageAmount;
  const approval = (summary.decisions ?? []).find((decision) => decision.applicationId === application.applicationId && decision.decisionType === "APPROVE");
  const reportBase: ReportLine[] = [
    { label: "사건번호", value: summary.incident.incidentNumber },
    { label: "신청인", value: summary.customerProfile?.name ?? "확인 중" },
    { label: "승인 일시", value: formatDateTime(approval?.decidedAt) },
    { label: "배상 결정액", value: approval?.amount != null ? won(approval.amount) : "확인 중" },
  ];
  const noticeLines: ReportLine[] = [...reportBase, { label: "통지 내용", value: "승인된 자율배상금의 고객 계좌 지급 처리 및 결과 회신 요청" }];
  const paymentLines: ReportLine[] = [...reportBase, { label: "지급 결과", value: paid ? "영업점 지급 완료 결과 수신" : "영업점 지급 결과 대기 중" }];
  const compensationDecisions = (summary.decisions ?? []).filter((decision) => decision.applicationId === application.applicationId);
  const compensationDecision = compensationDecisions[0];
  const compensationResult = status === "WITHDRAWN" ? "철회" : compensationDecision?.decisionType === "REJECT" ? "반려" : "승인";
  const reviewLines: ReportLine[] = [
    { label: "사건번호", value: summary.incident.incidentNumber },
    { label: "신청인", value: summary.customerProfile?.name ?? "확인 중" },
    { label: "확정 피해액", value: confirmed !== undefined ? won(confirmed) : "확인 중" },
    { label: "심사 항목", value: `${exclusions.length + faults.length}건` },
  ];
  const compensationDecisionLines: ReportLine[] = [
    ...reviewLines,
    { label: "심사 결과", value: compensationResult },
    { label: "결정 일시", value: formatDateTime(compensationDecision?.decidedAt) },
    { label: "판단 사유", value: compensationDecision?.reason ?? (status === "WITHDRAWN" ? "고객 철회로 절차 종료" : "확인 중") },
    ...(compensationDecision?.amount != null ? [{ label: "배상 결정액", value: won(compensationDecision.amount) }] : []),
  ];
  const compensationStepLabels = ended
    ? ["신청서 검토 및 심사", "최종 결정 (반려·철회)", "절차 종료"]
    : ["신청서 검토 및 심사", "영업점 지급 통지", "영업점 지급 완료 수신", "절차 종료"];
  const compensationStepDone = ended
    ? [true, true, true]
    : [approved, notified, paid, status === "COMPLETED"];

  function compensationHistoryReport(index: number) {
    if (ended) {
      if (index === 0) return <RefundReport kind="자율배상 업무 기록" title="신청서 검토 및 심사 기록" recipient="담당 직원" state="심사 완료" lines={reviewLines} />;
      if (index === 1) return <RefundReport kind="자율배상 업무 기록" title="자율배상 최종 결정 기록" recipient="담당 직원" state="처리 완료" lines={compensationDecisionLines} />;
      return <ReviewHistory decisions={compensationDecisions} />;
    }
    if (index === 0) return <RefundReport kind="자율배상 업무 기록" title="신청서 검토 및 심사 기록" recipient="담당 직원" state="심사 완료" lines={compensationDecisionLines} />;
    if (index === 1) return <RefundReport kind="자율배상 업무 보고서" title="영업점 지급 통지 보고서" recipient="담당 영업점" state="전송 완료" lines={noticeLines} />;
    if (index === 2) return <RefundReport kind="자율배상 업무 보고서" title="영업점 지급 결과 수신 보고서" recipient="담당 직원" state="수신 완료" lines={paymentLines}>
      {status === "PAYOUT_PENDING" && paid && <>
        <p>지급 결과를 확인한 뒤 자율배상 절차를 종료해 주세요.</p>
        {canEdit && <button type="button" className={css.primary} disabled={busy} onClick={() => void finishCompensation()}>절차 종료</button>}
      </>}
    </RefundReport>;
    return <ReviewHistory decisions={compensationDecisions} />;
  }

  return <>
    <Steps labels={compensationStepLabels} done={compensationStepDone} selected={historyStep}
      onSelect={(index) => setHistoryStep((current) => current === index ? null : index)} />
    <Message message={message} />
    {historyStep !== null ? <HistoryView title={compensationStepLabels[historyStep]}>
      {compensationHistoryReport(historyStep)}
    </HistoryView>
      : ended ? null
      : status === "APPROVED" ? <RefundReport kind="자율배상 업무 보고서" title="영업점 지급 통지 보고서" recipient="담당 영업점" state="전송 전" lines={noticeLines}>
        <p>승인된 자율배상금을 고객 계좌로 지급하도록 영업점에 요청합니다.</p>
        {canEdit && <button type="button" className={css.primary} disabled={busy} onClick={() => void notifyBranch()}>영업점에 통지 보내기</button>}
      </RefundReport>
      : status === "PAYOUT_PENDING" && !paid ? <RefundReport kind="자율배상 업무 보고서" title="영업점 지급 결과 수신 보고서" recipient="담당 직원" state="수신 대기" lines={paymentLines}
        waiting="영업점의 지급 완료 결과를 기다리고 있습니다." />
      : status === "PAYOUT_PENDING" ? <RefundReport kind="자율배상 업무 보고서" title="영업점 지급 결과 수신 보고서" recipient="담당 직원" state="수신 완료" lines={paymentLines}>
        <p>지급 결과를 확인한 뒤 자율배상 절차를 종료해 주세요.</p>
        {canEdit && <button type="button" className={css.primary} disabled={busy} onClick={() => void finishCompensation()}>절차 종료</button>}
      </RefundReport>
      : status === "COMPLETED" ? <RefundReport kind="자율배상 업무 보고서" title="영업점 지급 결과 수신 보고서" recipient="담당 직원" state="수신 완료" lines={paymentLines}>
        <p>담당자가 지급 결과를 확인하여 자율배상 절차를 종료했습니다.</p>
      </RefundReport>
      : reviewStep()}
  </>;

  // 1단계 신청서 검토 및 심사: 점검 항목 판단 → 배상액 산정 → 최종 결정을 한 화면에서 이어서 한다.
  function reviewStep() {
    // 점검 항목 → 배상액 산정 → 최종 결정을 각각 카드로 나눠, 지금 어느 단계를 보고 있는지 한눈에 구분되게 한다.
    return <>
    <section className={css.card} aria-label="자율배상 점검 항목">
      {loadError ? <p role="alert">{loadError}</p> : !items ? <p role="status">점검 항목을 불러오는 중입니다.</p> : <>
        <h3 className={css.sectionTitle}>자율배상 적용 제외 항목</h3>
        {checkTable(exclusions)}
        <h3 className={css.sectionTitle}>과실 관련 사실 및 근거</h3>
        {checkTable(faults)}
        {canEdit && !decided && <div className={css.actions}>
          <button type="button" className={css.outline} disabled={busy || changedChecks.length === 0} onClick={() => void saveChecks()}>
            점검 결과 저장{changedChecks.length > 0 ? ` (${changedChecks.length})` : ""}
          </button>
        </div>}
      </>}
    </section>
    <section className={css.card}>
      <div className={css.cardHead}><div>
        <h2>자율배상 배상액 산정</h2>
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
        aria-label="배상비율" onChange={(event) => setRate(Number(event.target.value))} />
      <div className={css.rows}><div className={css.note}><span>0%</span><span>50%</span><span>100%</span></div></div>
      <div className={css.bigAmount}>
        <p>산정 배상액</p>
        <strong>{previewAmount !== undefined ? won(previewAmount) : "—"}</strong>
        {/* 미리보기 숫자는 승인에 쓸 수 없으므로 서버 확정 전이라는 것을 알린다. */}
        {previewAmount !== undefined && !confirmedCalculation && canCalculate && <p role="status">서버에서 배상액을 확정하는 중입니다</p>}
        {/* 계산이 막힌 이유라 환급액 자료가 없을 때만 알린다. */}
        {!refundsDone && <p>계좌별 환급액 자료를 기다리고 있습니다</p>}
      </div>
      {calculation && calculation.accountCalculations.length > 0 && <table className={css.table}>
        <thead><tr><th>사기이용계좌</th><th className={css.right}>피해 거래 합</th><th className={css.right}>배상 대상 합</th><th className={css.right}>계좌 환급금</th><th className={css.right}>차감 환급금</th><th className={css.right}>배상 기준</th></tr></thead>
        <tbody>{calculation.accountCalculations.map((account) => <tr key={accountKey(account)}>
          <th scope="row">{account.fraudBankCode} {maskAccountNumber(account.fraudAccountNumber)}</th>
          <td className={css.right}>{won(account.damageAmount)}</td><td className={css.right}>{won(account.targetAmount)}</td>
          <td className={css.right}>{won(account.refundAmount)}</td><td className={css.right}>− {won(account.allocatedRefund)}</td>
          <td className={css.right}>{won(account.baseAmount)}</td>
        </tr>)}</tbody>
      </table>}
      {/* 계산 결과 아래에서 비슷한 과거 사건의 확정 결정을 참고한다. 적용하면 위 슬라이더를 옮기고 서버가 그 비율로 다시 계산한다. */}
      <SimilarRatePanel incidentId={incidentId} version={summary.version} canApply={canEdit && !decided} currentRate={rate}
        onApply={setRate} />
    </section>
    <section className={css.card} aria-label="자율배상 최종 결정">
      <div className={css.cardHead}><div>
        <h2>자율배상 최종 결정</h2>
      </div></div>
      {canEdit && <DecisionForm busy={busy} disabled={decided}
        options={[{ value: "APPROVE", label: "승인", disabled: !confirmedCalculation || confirmedCalculation.compensationAmount === 0 }, { value: "REJECT", label: "반려" }]}
        onSubmit={decide} />}
    </section>
    </>;
  }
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
    </section>
  </>;
}