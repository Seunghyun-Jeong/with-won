"use client";

import { useId, useState, type FormEvent } from "react";
import styles from "../../page.module.css";
import { TextLink } from "../workspace";
import { saveReviewValue, useReviewDraft, useReviewValue } from "./review-session";
import css from "./case-notes.module.css";

type Note = { text: string; time: string; author?: string; source?: string };
const example: Note = { text: "실제 거래 로그를 받아 확인할 예정입니다.", time: "12.07 15:45", author: "김다은" };

export function useCaseNotes(incidentId: string) {
  const stored = useReviewValue(incidentId, "memo");
  try {
    const notes: unknown = JSON.parse(stored || "[]");
    return Array.isArray(notes) ? notes as Note[] : [];
  } catch {
    return [];
  }
}

export function CaseNotes({ incidentId, source, historyHref, readOnly = false }: {
  incidentId: string; source?: string; historyHref?: string; readOnly?: boolean;
}) {
  const [draft, setDraft] = useReviewDraft(incidentId, "memo.draft");
  const notes = useCaseNotes(incidentId);
  const [feedback, setFeedback] = useState("");
  const inputId = useId();

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!draft.trim()) return;
    const time = new Intl.DateTimeFormat("ko-KR", {
      month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", hour12: false, timeZone: "Asia/Seoul",
    }).format(new Date());
    const note = { text: draft.trim(), time, author: "김다은", source };
    saveReviewValue(incidentId, "memo", JSON.stringify([note, ...notes]));
    setDraft("");
    setFeedback("메모를 저장했습니다.");
  }

  return <div className={css.notes}>
    {!readOnly && <form onSubmit={submit}>
      <label htmlFor={inputId}>내부 메모</label>
      {source && <small>관련 자료 · {source}</small>}
      <textarea id={inputId} rows={4} value={draft} onChange={(event) => {
        setDraft(event.target.value);
        setFeedback("");
      }} placeholder="확인한 사실, 판단 근거, 다음 할 일을 남겨 주세요." />
      <div className={css.actions}>
        <small role="status">{feedback || (draft.trim() ? "작성 중인 내용은 이 탭에서 유지됩니다." : "고객에게 표시되지 않는 검토 기록입니다.")}</small>
        <button type="submit" className={styles.primary} disabled={!draft.trim()}>메모 저장</button>
      </div>
    </form>}
    <div className={css.actions}><strong>최근 기록</strong>{historyHref && <TextLink href={historyHref}>처리 이력</TextLink>}</div>
    <ol>
      {[...notes, ...(incidentId === "125" ? [example] : [])].map((note, index) => (
        <li key={`${note.time}-${index}`}>
          <div className={css.actions}><strong>{note.author ?? "김다은"}</strong><small>{note.time}</small></div>
          {note.source && <small>관련 자료 · {note.source}</small>}
          <p>{note.text}</p>
        </li>
      ))}
    </ol>
    {notes.length === 0 && incidentId !== "125" && <p>작성된 메모가 없습니다.</p>}
  </div>;
}
