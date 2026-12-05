"use client";

import { useId, useLayoutEffect, useRef, useState, type KeyboardEvent } from "react";
import { Pill } from "../../incident-list";
import type { EvidenceCheck } from "../../employee-service";
import { EvidencePreviews } from "./evidence-line-preview";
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

// 팝업과 펼친 목록(승인 화면)이 같이 쓰는 근거 상세: 이유, 인용문, 원본 줄 미리보기.
// incidentId가 없으면 인용문만 보이고 원본 미리보기는 그리지 않는다.
export function CheckDetails({ check, incidentId }: { check: Partial<EvidenceCheck>; incidentId?: string }) {
  const evidence = check.evidence ?? [];
  const quoted = evidence.filter(({ quote }) => quote !== null);
  return <>
    <span className={css.checkReasons}>{reasonsOf(check).map((reason) => <span key={reason}>{reason}</span>)}</span>
    {quoted.length > 0 && <span className={css.checkQuotes}>
      {quoted.map(({ quote, verified }, index) =>
        <q key={index}>{quote}{verified ? "" : " (원문에서 찾지 못함)"}</q>)}
    </span>}
    {incidentId && evidence.length > 0 && <EvidencePreviews incidentId={incidentId} evidence={evidence} />}
  </>;
}

// 근거가 확인된 항목은 대부분이라 표시하지 않고, 확인이 필요한 항목에만 배지를 붙인다.
// incidentId는 실제 모드에서만 넘긴다. 없으면 인용문만 보이고 원본 미리보기는 그리지 않는다.
export function CheckedText({ text, check, incidentId }: { text: string; check?: Partial<EvidenceCheck> | null; incidentId?: string }) {
  const [hovered, setHovered] = useState(false);
  const [focused, setFocused] = useState(false);
  const popupId = useId();
  const popupRef = useRef<HTMLSpanElement>(null);
  const open = hovered || focused;
  // 배지가 줄 오른쪽에 있으면 팝업이 화면 밖으로 나가서, 열릴 때 위치를 재서 화면 안으로 옮긴다.
  useLayoutEffect(() => {
    const popup = popupRef.current;
    if (!popup) return;
    // 팝업이 모바일 viewport를 넓혀 innerWidth가 커지므로, 팝업을 숨기고 화면 폭을 읽는다.
    popup.style.display = "none";
    const viewportWidth = document.documentElement.clientWidth;
    popup.style.display = "";
    popup.style.left = "0px";
    const { left, right } = popup.getBoundingClientRect();
    const shift = Math.max(Math.min(0, viewportWidth - 16 - right), 16 - left);
    popup.style.left = `${shift}px`;
  }, [open]);
  if (!check?.status || check.status === "VERIFIED") return <>{text}</>;
  const evidence = check.evidence ?? [];
  // 미리보기가 들어오며 팝업 폭이 바뀌면 위치 보정이 어긋나서, 미리보기를 그리는 팝업은 처음부터 최대 폭으로 둔다.
  const withPreview = Boolean(incidentId) && evidence.length > 0;
  const closeOnEscape = (event: KeyboardEvent) => {
    if (event.key !== "Escape") return;
    setHovered(false);
    setFocused(false);
  };
  return <>
    {splitByPhrases(text, open ? check.unverifiedAmounts ?? [] : []).map((part, index) =>
      part.underline ? <mark key={index} className={css.unverifiedMark}>{part.text}</mark> : part.text)}{" "}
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
