"use client";

import type { ReactNode } from "react";
import { Pill } from "../../incident-list";
import type { EvidenceCheck } from "../../employee-service";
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
export function CheckDetails({ check, incidentId }: { check: Partial<EvidenceCheck>; incidentId?: string }) {
  const evidence = check.evidence ?? [];
  return <>
    <span className={css.checkReasons}>{reasonsOf(check).map((reason) => <span key={reason}>{reason}</span>)}</span>
    <EvidenceQuotes evidence={evidence} />
    {incidentId && evidence.length > 0 && <EvidencePreviews incidentId={incidentId} evidence={evidence} />}
  </>;
}

// 근거 검증 결과마다 배지를 붙인다. 타임라인은 TimelineText가 확인됨을 걸러서 넘기고, 사건 요약은 배지를 쓰지 않는다(12-07 결정).
// 확인됨은 Pill의 회색, 확인 필요(NEEDS_CHECK, NO_EVIDENCE)는 주황이라 확인 필요가 더 눈에 띈다.
// status가 없는 행(담당자가 고친 행)은 AI 검증 결과가 아니라 배지를 붙이지 않는다.
// 배지는 표시만 한다. 원본 근거 줄은 타임라인 문구의 호버 미리보기와 모달(timeline-evidence.tsx)에서 본다.
// renderText를 주면 문구를 그 함수로 감싸 그린다. 배지는 감싸지 않는다.
export function CheckedText({ text, check, renderText = (children) => children }: {
  text: string; check?: Partial<EvidenceCheck> | null; renderText?: (children: ReactNode) => ReactNode;
}) {
  if (!check?.status) return <>{renderText(text)}</>;
  const label = check.status === "VERIFIED" ? "근거 확인됨" : "근거 확인 필요";
  return <>{renderText(text)} <span className={css.checkBadge}><Pill value={label} /></span></>;
}
