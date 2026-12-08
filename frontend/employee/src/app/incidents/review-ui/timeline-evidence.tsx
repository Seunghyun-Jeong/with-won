"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";
import type { EvidenceCheck } from "../../employee-service";
import { CheckedText, EvidenceQuotes } from "./checked-text";
import { EvidenceDialog } from "./evidence-dialog";
import { EvidencePreviews } from "./evidence-line-preview";
import { usePopupPosition } from "./use-popup-position";
import css from "./review.module.css";

// 목록을 지나가는 커서마다 원본 PNG를 받지 않도록, 이만큼 머문 뒤에야 미리보기를 연다.
const hoverDelayMs = 300;

function EvidenceTrigger({ time, text, evidence, incidentId, children }: {
  time: string; text: string; evidence: NonNullable<EvidenceCheck["evidence"]>; incidentId: string; children: ReactNode;
}) {
  const [hovered, setHovered] = useState(false);
  const [modalOpen, setModalOpen] = useState(false);
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);
  const popupRef = useRef<HTMLSpanElement>(null);
  const open = hovered && !modalOpen;
  usePopupPosition(popupRef, open);

  const stopHover = () => {
    clearTimeout(timer.current);
    setHovered(false);
  };
  useEffect(() => () => clearTimeout(timer.current), []);
  useEffect(() => {
    if (!open) return;
    const closeOnEscape = (event: KeyboardEvent) => { if (event.key === "Escape") stopHover(); };
    document.addEventListener("keydown", closeOnEscape);
    return () => document.removeEventListener("keydown", closeOnEscape);
  }, [open]);

  return <>
    <span className={css.evidenceTrigger}
      onMouseEnter={() => { timer.current = setTimeout(() => setHovered(true), hoverDelayMs); }} onMouseLeave={stopHover}>
      <button type="button" aria-haspopup="dialog" onClick={() => { stopHover(); setModalOpen(true); }}>{children}</button>
      {open && <span ref={popupRef} role="tooltip" className={`${css.checkPopup} ${css.checkPopupWide}`}>
        <EvidencePreviews incidentId={incidentId} evidence={evidence} />
      </span>}
    </span>
    {modalOpen && <EvidenceDialog title="타임라인 근거 원본" subtitle={`${time} ${text}`} footer="증빙자료 원본 열람" onClose={() => setModalOpen(false)}>
      <section className={css.dialogPanel}>
        <EvidenceQuotes evidence={evidence} />
        <EvidencePreviews incidentId={incidentId} evidence={evidence} size="large" />
      </section>
    </EvidenceDialog>}
  </>;
}

// 원본 위치(서류 버전과 줄 번호)가 있는 근거가 하나라도 있는 항목만 문구를 근거 보기 트리거로 만든다.
// 담당자가 고친 행, 근거 없는 항목, 데모 모드와 편집 화면(incidentId 없음)은 글만 보인다.
// 타임라인은 확인이 필요한 항목에만 배지를 붙인다(12-07 결정: 확인됨 배지가 줄마다 붙으면 확인 필요 항목이 묻힌다).
export function TimelineText({ time, text, check, incidentId }: {
  time: string; text: string; check?: Partial<EvidenceCheck> | null; incidentId?: string;
}) {
  const evidence = check?.evidence ?? [];
  const located = evidence.some(({ evidenceVersionId, seq }) => evidenceVersionId !== null && seq !== null);
  const badgeCheck = check?.status === "VERIFIED" ? null : check;
  if (!incidentId || !located) return <CheckedText text={text} check={badgeCheck} />;
  return <CheckedText text={text} check={badgeCheck}
    renderText={(children) => <EvidenceTrigger time={time} text={text} evidence={evidence} incidentId={incidentId}>{children}</EvidenceTrigger>} />;
}
