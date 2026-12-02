"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useId, useState, type FormEvent, type ReactNode } from "react";
import { damageReviewHref } from "../../damage-review-routes";
import styles from "../../page.module.css";
import { refundReviewHref, type RefundReviewScreen } from "../../refund-review-routes";
import { damageTotal, formatWon, oneTransaction, twoTransactions, useConfirmedTransactions } from "../damage-review-ui/damage-transactions";
import { CaseBanner, InfoCard, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { RefundEligibility } from "./refund-eligibility";
import { RefundObjection, SubmittedRefund } from "./refund-results";
import { saveRefundDecision, saveRefundDraft, useRefundDecision, useRefundDraft, type Evidence, type RefundDecision, type RefundDraft } from "./refund-session";
import css from "./refund-review.module.css";

const defaultEvidence: Evidence[] = ["application", "transactions"];
const empty: RefundDraft = { reason: "", evidence: defaultEvidence };
const submittedExample: RefundDraft = { ...empty, reason: "신청인과 피해 거래를 확인했습니다." };
const rejectedExample: RefundDraft = { ...empty, reason: "확정 거래와 신청서 간 불일치로 피해 사실을 확인할 수 없습니다." };
const limit = 500;
const primary = `${styles.primary} ${css.primary}`;
const danger = `${styles.danger} ${css.primary}`;
const back = `${styles.button} ${css.back}`;

function CompactPage({ trail, title, description, children, actions, note, framed }: {
  trail: ReactNode; title: string; description: string; children: ReactNode; actions: ReactNode; note?: string; framed?: boolean;
}) {
  return <main className={`${styles.main} ${work.compactPage} ${css.compact}`} data-confirm={!!note || undefined} data-refund-framed={framed || undefined}>
    <WorkspaceTitle trail={<span className={css.trail}>{trail}</span>} title={title} description={description} />
    <CaseBanner subtitle="김○○ · 담당 직원 검토" />
    {children}
    {note && <p className={css.note}>{note}</p>}
    <div className={`${styles.actions} ${css.actions}`}>{actions}</div>
  </main>;
}

function Panel({ title, children }: { title: string; children: ReactNode }) {
  return <section className={`${work.panel} ${css.panel}`}><h2>{title}</h2>{children}</section>;
}

function ReasonField({ label, value, onChange, invalid }: { label: string; value: string; onChange?: (value: string) => void; invalid?: boolean }) {
  const id = useId();
  return <div className={css.reasonField}>
    <label htmlFor={id}>{label} <small>필수</small></label>
    <div className={css.textarea} data-invalid={invalid || undefined}>
      <textarea id={id} rows={5} value={value} onChange={onChange ? (event) => onChange(event.target.value) : undefined}
        readOnly={!onChange} maxLength={limit} placeholder={`${label}를 입력해 주세요.`} aria-invalid={invalid || undefined}
        aria-describedby={invalid ? `${id}-error` : undefined} />
      <span>{value.length} / {limit}</span>
    </div>
    {invalid && <p id={`${id}-error`} className={css.error} role="alert">{label}를 입력해 주세요.</p>}
  </div>;
}

function EvidenceFields({ selected, transactionLabel, detailed, rejection, invalid, onChange }: {
  selected: Evidence[]; transactionLabel: string; detailed?: boolean; rejection?: boolean; invalid?: boolean; onChange?: (evidence: Evidence[]) => void;
}) {
  function toggle(evidence: Evidence, checked: boolean) {
    onChange?.(checked ? [...selected, evidence] : selected.filter((item) => item !== evidence));
  }

  return <fieldset className={css.evidenceFields}>
    <legend>근거 <small>필수 · 1개 이상</small></legend>
    <label><input type="checkbox" checked={selected.includes("application")} disabled={!onChange} onChange={(event) => toggle("application", event.target.checked)} />
      <strong>피해구제 신청서</strong>{detailed && <span>v2</span>}</label>
    <label><input type="checkbox" checked={selected.includes("transactions")} disabled={!onChange} onChange={(event) => toggle("transactions", event.target.checked)} />
      <strong>{rejection ? `확정 거래 ${transactionLabel}` : "확정 피해 거래"}</strong><span>{rejection ? "대조 내역" : transactionLabel}</span></label>
    <label><input type="checkbox" disabled /><strong>보완 자료</strong><span>미해결 보완 요청 없음</span></label>
    {invalid && <p className={css.error} role="alert">신청서 또는 확정 거래 근거를 1건 이상 선택해 주세요.</p>}
  </fieldset>;
}

function isValid(draft: RefundDraft) {
  return draft.reason.trim().length > 0 && draft.reason.length <= limit && draft.evidence.length > 0;
}

function evidenceText(draft: RefundDraft, ids: string[], rejection = false) {
  return [
    draft.evidence.includes("application") && "피해구제 신청서 v2",
    draft.evidence.includes("transactions") && `확정 거래 ${ids.join("·")}${rejection ? " 대조 내역" : ""}`,
  ].filter(Boolean).join(" · ");
}

export function RefundReview({ incidentId, screen }: { incidentId: string; screen: RefundReviewScreen }) {
  const router = useRouter();
  const [mode, setMode] = useState<"submit" | "reject">("submit");
  const [attempted, setAttempted] = useState(false);
  const outcome = useRefundDecision(incidentId);
  const editing = useRefundDraft(incidentId, "decision");
  const rejecting = useRefundDraft(incidentId, "reject");
  const confirmed = useConfirmedTransactions(incidentId);
  const transactions = confirmed ?? twoTransactions;
  const exampleIds = (confirmed ?? oneTransaction).map(({ id }) => id);
  const selection = `${transactions.length}건 · ${formatWon(damageTotal(transactions))}`;
  const current = editing ?? empty;
  const approval = editing ?? submittedExample;
  const rejection = rejecting ?? rejectedExample;
  const approvalIds = approval.transactionIds ?? exampleIds;
  const rejectionIds = rejection.transactionIds ?? exampleIds;
  const detail = `/incidents/${encodeURIComponent(incidentId)}`;
  const href = (next: RefundReviewScreen) => refundReviewHref(incidentId, next);
  const link = (next: RefundReviewScreen, label: string) => <Link className={back} href={href(next)}>{label}</Link>;
  const crumb = (label: string) => <span className={css.crumb}><Link href="/incidents/mine">사건 목록</Link><span>›</span>
    <Link href={detail}>RF-2026-0125</Link><span>›</span>{label}</span>;

  function previewDecision(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const draft = { ...current, transactionIds: transactions.map(({ id }) => id) };
    if (mode === "reject") {
      if (!rejecting) saveRefundDraft(incidentId, "reject", draft);
      router.push(href("reject"));
      return;
    }
    saveRefundDraft(incidentId, "decision", draft);
    router.push(href(isValid(draft) ? "confirm" : "validation"));
  }

  function beginRejection() {
    if (!rejecting) {
      saveRefundDraft(incidentId, "reject", { ...approval, reason: "", transactionIds: approvalIds });
    }
    router.push(href("reject"));
  }

  function previewRejection(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setAttempted(true);
    if (!isValid(rejection)) return;
    saveRefundDraft(incidentId, "reject", { ...rejection, transactionIds: rejectionIds });
    router.push(href("reject-confirm"));
  }

  function record(result: RefundDecision["outcome"], draft: RefundDraft, transactionIds: string[]) {
    if (outcome || !isValid(draft)) return;
    saveRefundDecision(incidentId, { reason: draft.reason.trim(), evidence: draft.evidence, transactionIds, outcome: result });
    router.replace(href(result));
  }

  if (screen === "eligibility") return <RefundEligibility incidentId={incidentId} decision={outcome} />;
  if (screen === "objection") return <RefundObjection incidentId={incidentId} />;
  if ((outcome?.outcome ?? screen) === "submitted") return <SubmittedRefund incidentId={incidentId} decision={outcome}
    evidence={outcome ? evidenceText(outcome, outcome.transactionIds) : ""} />;
  if ((outcome?.outcome ?? screen) === "rejected") return <CompactPage trail="환급 / 처리 결과" title="환급 반려 · 절차 종료"
    description="환급 반려 결과를 기록하고 진행 중인 자율배상 상태를 확인합니다."
    actions={<Link className={primary} href={damageReviewHref(incidentId)}>종합 심사</Link>}>
    <div className={work.columns}>
      <Panel title="절차 결과">
        <InfoCard label="환급" description="반려 완료 · 판단 사유 및 근거 기록" />
        <InfoCard label="자율배상" description="결정 전" />
        {outcome && <>
          <InfoCard label="판단 사유" description={outcome.reason} />
          <InfoCard label="선택 근거" description={evidenceText(outcome, outcome.transactionIds, true)} />
        </>}
      </Panel>
      <Panel title="통지 및 종결">
        <InfoCard label="고객 통지" description="환급 반려 통지 상태는 처리 이력에서 확인합니다." />
        <InfoCard label="사건 상태" description="진행 중" />
      </Panel>
    </div>
  </CompactPage>;

  if (screen === "decision") return <CompactPage trail={crumb("환급 최종 결정")} title="환급 최종 결정" framed
    description="담당 직원이 확인한 증빙을 바탕으로 금감원에 제출하거나 반려합니다."
    actions={<>{link("eligibility", "이전 심사")}
      <button className={primary} type="submit" form="refund-decision">결정 검토</button></>}>
    <div className={work.columns}>
      <Panel title="심사 근거">
        <InfoCard label="피해구제 신청서" description="신청인 및 피해 거래 확인" />
        <InfoCard label="확정 피해 거래" description={`${selection}\n${transactions.map(({ id }) => id).join(" · ")}`} />
        <InfoCard label="미해결 보완 요청" description="없음 · 환급 심사 진행 가능" />
      </Panel>
      <Panel title="환급 최종 결정">
        <form id="refund-decision" className={css.form} onSubmit={previewDecision}>
          <fieldset className={css.types}>
            <legend>결정 유형 <small>필수</small></legend>
            <div>
              <label><input type="radio" name="type" checked={mode === "submit"} onChange={() => setMode("submit")} />
                <span><strong>금감원 제출</strong><small>환급 절차를 계속합니다</small></span></label>
              <label><input type="radio" name="type" checked={mode === "reject"} onChange={() => setMode("reject")} />
                <span><strong>반려</strong><small>반려 사유를 고객에게 알립니다</small></span></label>
            </div>
          </fieldset>
          <ReasonField label="판단 사유" value={current.reason} onChange={(reason) => saveRefundDraft(incidentId, "decision", { ...current, reason })} />
          <EvidenceFields selected={current.evidence} transactionLabel={selection}
            onChange={(evidence) => saveRefundDraft(incidentId, "decision", { ...current, evidence })} />
          <p className={css.formNote}>작성 중인 내용은 이 탭에서 유지됩니다. 금감원 제출 · 반려 · 철회 시 환급 절차가 종료됩니다.</p>
        </form>
      </Panel>
    </div>
  </CompactPage>;

  if (screen === "validation") {
    const invalid = editing ?? { reason: "", evidence: [] };
    return <CompactPage trail={crumb("환급 최종 결정")} title="환급 결정 · 입력 확인"
      description="판단 사유와 근거를 입력한 뒤 결정을 확인할 수 있습니다."
      actions={<>{link("decision", "결정 화면 돌아가기")}<button className={primary} type="button" onClick={() => {
        saveRefundDraft(incidentId, "decision", { ...submittedExample, transactionIds: exampleIds });
        router.push(href("confirm"));
      }}>입력 완료 예시로 계속</button></>}>
      <div className={work.columns}>
        <Panel title="확인 필요"><div className={css.form}>
          <ReasonField label="판단 사유" value={invalid.reason} invalid={!invalid.reason.trim()} />
          <EvidenceFields selected={invalid.evidence} transactionLabel={selection} invalid={!invalid.evidence.length} />
        </div></Panel>
        <Panel title="입력 완료 예시"><div className={css.form}>
          <ReasonField label="판단 사유" value={submittedExample.reason} />
          <EvidenceFields selected={defaultEvidence} transactionLabel={exampleIds.join("·")} detailed />
          <InfoCard label="결정 가능 상태" description="사유와 근거 입력 완료" />
        </div></Panel>
      </div>
    </CompactPage>;
  }

  if (screen === "confirm") return <CompactPage trail="검토 및 확인" title="환급 최종 결정 확인"
    description="금감원 제출 또는 반려 전에 판단 사유와 근거를 확인합니다."
    note="결정이 기록되면 환급 절차가 종료됩니다."
    actions={<>{link("decision", "돌아가기")}
      <button className={primary} type="button" disabled={!isValid(approval)} onClick={() => record("submitted", approval, approvalIds)}>금감원 제출</button>
      <button className={danger} type="button" onClick={beginRejection}>반려 사유 입력</button></>}>
    <section className={css.confirmBox}>
      <strong>판단 사유 및 근거</strong>
      <p>{isValid(approval) ? `${evidenceText(approval, approvalIds)}. 반려 시 해당 판단 사유를 별도로 기록합니다.` : "판단 사유와 근거를 입력해 주세요."}</p>
      {editing?.reason.trim() && <p>{editing.reason}</p>}
    </section>
  </CompactPage>;

  if (screen === "reject") return <CompactPage trail={crumb("환급 반려")} title="환급 반려 사유 입력"
    description="반려 사유와 근거를 입력해야 결정을 확인할 수 있습니다."
    actions={<>{link(editing && !isValid(editing) ? "decision" : "confirm", "환급 결정 돌아가기")}<button className={danger}
      type="submit" form="refund-rejection">반려 사유 확인</button></>}>
    <div className={work.columns}>
      <Panel title="필수 입력">
        <form id="refund-rejection" className={css.form} onSubmit={previewRejection}>
          <ReasonField label="반려 사유" value={rejection.reason} invalid={attempted && !rejection.reason.trim()}
            onChange={(reason) => saveRefundDraft(incidentId, "reject", { ...rejection, reason, transactionIds: rejectionIds })} />
          <EvidenceFields selected={rejection.evidence} transactionLabel={rejectionIds.join("·")} detailed rejection
            invalid={attempted && !rejection.evidence.length}
            onChange={(evidence) => saveRefundDraft(incidentId, "reject", { ...rejection, evidence, transactionIds: rejectionIds })} />
        </form>
      </Panel>
      <Panel title="다음 단계"><InfoCard label="확정 조건" description="반려 사유와 근거를 확인한 뒤 반려를 확정할 수 있습니다." /></Panel>
    </div>
  </CompactPage>;

  return <CompactPage trail={crumb("환급 반려")} title="환급 반려 최종 확인" description="검토한 사유로 환급을 반려합니다."
    actions={<>{link("reject", "반려 사유 수정")}<button className={primary} type="button" disabled={!isValid(rejection)}
      onClick={() => record("rejected", rejection, rejectionIds)}>환급 반려 확정</button></>}>
    <div className={work.columns}>
      <Panel title="기록할 반려 내용">
        <InfoCard label="판단 사유" description={rejection.reason} />
        <InfoCard label="선택 근거" description={evidenceText(rejection, rejectionIds, true)} />
      </Panel>
      <Panel title="처리 결과">
        <InfoCard label="환급" description="반려 확정 시 환급 종료" />
        <InfoCard label="자율배상" description="기존 상태 유지" />
      </Panel>
    </div>
  </CompactPage>;
}
