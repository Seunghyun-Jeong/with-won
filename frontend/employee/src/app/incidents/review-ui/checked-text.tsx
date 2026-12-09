"use client";

import { useState, type ReactNode } from "react";
import { Pill } from "../../incident-list";
import type { EvidenceCheck } from "../../employee-service";
import { EvidenceDialog } from "./evidence-dialog";
import { EvidencePreviews } from "./evidence-line-preview";
import css from "./review.module.css";

function reasonsOf({ evidence = [], unknownLabels = [], unverifiedAmounts = [] }: Partial<EvidenceCheck>) {
  const reasons: string[] = [];
  if (unverifiedAmounts.length) reasons.push(`근거 줄에서 이 금액을 찾지 못했습니다: ${unverifiedAmounts.join(", ")}`);
  if (unknownLabels.length) reasons.push(`보낸 글에 없는 가명 라벨이라 실제 값으로 바꾸지 못했습니다: ${unknownLabels.join(", ")}`);
  if (!evidence.length) reasons.push("근거 인용문이 없습니다.");
  if (evidence.some(({ verified }) => !verified)) reasons.push("원문에서 찾지 못한 인용문이 있습니다.");
  return reasons.length ? reasons : ["근거 검증에서 확인이 필요하다고 표시했습니다."];
}

// 인용문 목록. 원문에서 못 찾은 인용문은 그렇다고 표시한다. 근거 팝업과 타임라인 근거 모달이 같이 쓴다.
export function EvidenceQuotes({ evidence }: { evidence: NonNullable<EvidenceCheck["evidence"]> }) {
  const quoted = evidence.filter(({ quote }) => quote !== null);
  if (!quoted.length) return null;
  return <span className={css.checkQuotes}>
    {quoted.map(({ quote, verified }, index) =>
      <q key={index}>{quote}{verified ? "" : " (원문에서 찾지 못함)"}</q>)}
  </span>;
}

// 팝업과 펼친 목록(승인 화면)이 같이 쓰는 근거 상세: 이유, 인용문, 원본 줄 미리보기.
// incidentId가 없으면 인용문만 보이고 원본 미리보기는 그리지 않는다.
// 근거가 확인된(VERIFIED) 항목은 확인이 필요한 이유가 없으니 이유 줄을 그리지 않는다(사건 상세 타임라인 근거 모달이 VERIFIED에도 이 컴포넌트를 쓴다).
export function CheckDetails({ check, incidentId }: { check: Partial<EvidenceCheck>; incidentId?: string }) {
  const evidence = check.evidence ?? [];
  return <>
    {check.status !== "VERIFIED" && <span className={css.checkReasons}>{reasonsOf(check).map((reason) => <span key={reason}>{reason}</span>)}</span>}
    <EvidenceQuotes evidence={evidence} />
    {incidentId && evidence.length > 0 && <EvidencePreviews incidentId={incidentId} evidence={evidence} />}
  </>;
}

// 원본 위치(서류 버전과 줄 번호)가 있는 근거가 하나라도 있어야 원본 줄 미리보기를 그릴 수 있다.
export function hasLocatedEvidence(check?: Partial<EvidenceCheck> | null) {
  return (check?.evidence ?? []).some(({ evidenceVersionId, seq }) => evidenceVersionId !== null && seq !== null);
}

// 분석 화면의 문장·배지에서 여는 근거 원본 팝업. 확인 필요면 이유를 먼저 보이고, 인용문과 원본 줄을 크게 보여 준다.
// children은 팝업 아래에 덧붙일 내용(예: 해당 검토 화면으로 이동 링크)이다.
export function EvidenceSourceDialog({ title, subtitle, check, incidentId, onClose, children }: {
  title: string; subtitle?: string; check: Partial<EvidenceCheck>; incidentId: string; onClose: () => void; children?: ReactNode;
}) {
  const evidence = check.evidence ?? [];
  return <EvidenceDialog title={title} subtitle={subtitle} footer="증빙자료 원본 열람" onClose={onClose}>
    <section className={css.dialogPanel}>
      {check.status && check.status !== "VERIFIED"
        && <span className={css.checkReasons}>{reasonsOf(check).map((reason) => <span key={reason}>{reason}</span>)}</span>}
      <EvidenceQuotes evidence={evidence} />
      {hasLocatedEvidence(check) ? <EvidencePreviews incidentId={incidentId} evidence={evidence} size="large" />
        : <p>원본 위치를 찾지 못했습니다. 증빙자료 검토 화면에서 서류를 직접 확인해 주세요.</p>}
      {children}
    </section>
  </EvidenceDialog>;
}

// 근거 검증 결과마다 배지를 붙인다. 타임라인은 TimelineText가 확인됨을 걸러서 넘긴다.
// 확인됨은 Pill의 회색, 확인 필요(NEEDS_CHECK, NO_EVIDENCE)는 주황이라 확인 필요가 더 눈에 띈다.
// status가 없는 행(담당자가 고친 행)은 AI 검증 결과가 아니라 배지를 붙이지 않는다.
// incidentId를 주면 배지가 버튼이 되어 근거 원본 팝업을 연다. 안 주면(타임라인, 승인 화면) 표시만 한다.
// renderText를 주면 문구를 그 함수로 감싸 그린다. 배지는 감싸지 않는다.
export function CheckedText({ text, check, incidentId, renderText = (children) => children }: {
  text: string; check?: Partial<EvidenceCheck> | null; incidentId?: string; renderText?: (children: ReactNode) => ReactNode;
}) {
  const [open, setOpen] = useState(false);
  if (!check?.status) return <>{renderText(text)}</>;
  const label = check.status === "VERIFIED" ? "근거 확인됨" : "근거 확인 필요";
  if (!incidentId) return <>{renderText(text)} <span className={css.checkBadge}><Pill value={label} /></span></>;
  return <>
    {renderText(text)}{" "}
    <button type="button" className={`${css.checkBadge} ${css.checkBadgeButton}`} aria-haspopup="dialog"
      aria-label={`${label} · 근거 원본 보기`} onClick={() => setOpen(true)}><Pill value={label} /></button>
    {open && <EvidenceSourceDialog title="근거 원본" subtitle={text} check={check} incidentId={incidentId} onClose={() => setOpen(false)} />}
  </>;
}
