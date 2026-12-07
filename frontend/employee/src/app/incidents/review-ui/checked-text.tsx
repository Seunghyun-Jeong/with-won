"use client";

import { useId, useRef, useState, type KeyboardEvent, type ReactNode } from "react";
import { Pill } from "../../incident-list";
import type { EvidenceCheck } from "../../employee-service";
import { EvidencePreviews } from "./evidence-line-preview";
import { usePopupPosition } from "./use-popup-position";
import css from "./review.module.css";

type Part = { text: string; underline: boolean };

// LLM 문장 그대로의 금액 표현을 표시 문장에서 찾아 나눈다. 못 찾은 표현은 조용히 다른 곳에 치지 않고 건너뛴다.
export function splitByPhrases(text: string, phrases: string[]): Part[] {
  const found = [...new Set(phrases)].filter(Boolean).sort((a, b) => b.length - a.length);
  if (!found.length) return [{ text, underline: false }];
  const pattern = new RegExp(found.map((phrase) => phrase.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")).join("|"), "g");
  const parts: Part[] = [];
  let last = 0;
  for (const match of text.matchAll(pattern)) {
    if (match.index > last) parts.push({ text: text.slice(last, match.index), underline: false });
    parts.push({ text: match[0], underline: true });
    last = match.index + match[0].length;
  }
  if (last < text.length) parts.push({ text: text.slice(last), underline: false });
  return parts;
}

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

// 근거가 확인된 항목은 대부분이라 표시하지 않고, 확인이 필요한 항목에만 배지를 붙인다.
// incidentId는 실제 모드에서만 넘긴다. 없으면 인용문만 보이고 원본 미리보기는 그리지 않는다.
// renderText를 주면 문구(밑줄 친 금액 포함)를 그 함수로 감싸 그린다. 배지와 배지 팝업은 감싸지 않는다.
export function CheckedText({ text, check, incidentId, renderText = (children) => children }: {
  text: string; check?: Partial<EvidenceCheck> | null; incidentId?: string; renderText?: (children: ReactNode) => ReactNode;
}) {
  const [hovered, setHovered] = useState(false);
  const [focused, setFocused] = useState(false);
  const popupId = useId();
  const popupRef = useRef<HTMLSpanElement>(null);
  const open = hovered || focused;
  usePopupPosition(popupRef, open);
  if (!check?.status || check.status === "VERIFIED") return <>{renderText(text)}</>;
  const evidence = check.evidence ?? [];
  // 미리보기가 들어오며 팝업 폭이 바뀌면 위치 보정이 어긋나서, 미리보기를 그리는 팝업은 처음부터 최대 폭으로 둔다.
  const withPreview = Boolean(incidentId) && evidence.length > 0;
  const closeOnEscape = (event: KeyboardEvent) => {
    if (event.key !== "Escape") return;
    setHovered(false);
    setFocused(false);
  };
  return <>
    {renderText(splitByPhrases(text, open ? check.unverifiedAmounts ?? [] : []).map((part, index) =>
      part.underline ? <mark key={index} className={css.unverifiedMark}>{part.text}</mark> : part.text))}{" "}
    <span className={css.checkBadge} onMouseEnter={() => setHovered(true)} onMouseLeave={() => setHovered(false)}>
      <button type="button" aria-describedby={open ? popupId : undefined}
        onFocus={() => setFocused(true)} onBlur={() => setFocused(false)} onKeyDown={closeOnEscape}>
        <Pill value="근거 확인 필요" />
      </button>
      {open && <span ref={popupRef} id={popupId} role="tooltip" className={`${css.checkPopup} ${withPreview ? css.checkPopupWide : ""}`}>
        <CheckDetails check={check} incidentId={incidentId} />
      </span>}
    </span>
  </>;
}
