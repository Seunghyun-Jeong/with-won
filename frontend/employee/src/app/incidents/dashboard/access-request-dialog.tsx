"use client";

import { useEffect, useRef, useState } from "react";
import { AccessRequestForm } from "../[incidentId]/access-request/access-request-form";
import css from "./access-request-dialog.module.css";

export function AccessRequestDialog({ incidentId, number, assignee, onClose }: {
  incidentId: number; number: string; assignee: string; onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [requestOpen, setRequestOpen] = useState(false);

  useEffect(() => {
    const element = dialog.current;
    element?.showModal();
    return () => { if (element?.open) element.close(); };
  }, []);

  return <dialog ref={dialog} className={css.dialog} aria-labelledby="access-dialog-title"
    onCancel={(event) => { event.preventDefault(); onClose(); }}>
    <header className={css.header}>
      <div>
        <p>{number}</p>
        <h2 id="access-dialog-title">{requestOpen ? "열람 권한 요청" : "사건 열람 제한"}</h2>
      </div>
      <button type="button" className={css.close} aria-label="팝업 닫기" onClick={onClose}>×</button>
    </header>
    <div className={css.body}>
      {requestOpen ? <AccessRequestForm key={incidentId} number={number} completed={false} embedded /> : <>
        <p className={css.notice}><strong>{assignee} 님이 담당하는 사건입니다.</strong></p>
        <p>고객 정보와 증빙 원본, AI 분석 및 심사 기록은 담당 직원만 열람할 수 있습니다.</p>
        <p>업무상 열람이 필요하면 권한을 요청해 주세요.</p>
        <div className={css.actions}>
          <button type="button" className={css.secondary} onClick={onClose}>닫기</button>
          <button type="button" className={css.primary} onClick={() => setRequestOpen(true)}>열람 권한 요청</button>
        </div>
      </>}
    </div>
    {requestOpen && <footer className={css.footer}>
      <button type="button" className={css.secondary} onClick={() => setRequestOpen(false)}>사건 안내로 돌아가기</button>
    </footer>}
  </dialog>;
}
