"use client";

import { useEffect, useRef, type ReactNode } from "react";
import css from "./review.module.css";
import styles from "../../page.module.css";

// 증빙 원본 모달, 신분증 대조, 타임라인 근거 원본이 같이 쓰는 모달 틀.
export function EvidenceDialog({ title, subtitle, footer, onClose, children }: {
  title: string; subtitle?: string; footer: string; onClose: () => void; children: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);

  return <dialog ref={ref} className={`${css.dialog} ${css.dialogWide}`} aria-labelledby="evidence-dialog-title"
    onCancel={(event) => { event.preventDefault(); onClose(); }}>
    <header className={css.dialogHeader}>
      <div><div><h1 id="evidence-dialog-title">{title}</h1>{subtitle && <p>{subtitle}</p>}</div></div>
      <button type="button" className={styles.button} onClick={onClose}>닫기</button>
    </header>
    {children}
    <footer className={css.dialogFooter}><p>{footer}</p></footer>
  </dialog>;
}
