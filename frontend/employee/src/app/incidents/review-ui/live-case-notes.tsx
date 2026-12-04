"use client";

import { useId, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { createNote, errorState, type IncidentNote } from "../../employee-service";
import styles from "../../page.module.css";
import { dateTime } from "../supplement-ui/supplement-confirm";
import css from "./case-notes.module.css";

type NoteItem = Pick<IncidentNote, "noteId" | "content" | "createdAt">;

export function LiveNoteList({ notes }: { notes: NoteItem[] }) {
  if (!notes.length) return <p>등록된 메모가 없습니다.</p>;
  return <ul>{notes.map(({ noteId, content, createdAt }) => <li key={noteId}>
    <time dateTime={createdAt}>{dateTime(createdAt)}</time> {content}
  </li>)}</ul>;
}

export function LiveCaseNotes({ incidentId, notes }: { incidentId: string; notes: NoteItem[] }) {
  const router = useRouter();
  const [draft, setDraft] = useState("");
  const [added, setAdded] = useState<NoteItem[]>([]);
  const [saving, setSaving] = useState(false);
  const [feedback, setFeedback] = useState("");
  const inputId = useId();
  // 저장 뒤 목록을 다시 받지 않으므로, 방금 붙인 항목이 이후 응답에 이미 들어 있으면 중복되지 않게 거른다.
  const shown = [...notes, ...added.filter(({ noteId }) => !notes.some((note) => note.noteId === noteId))];

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const content = draft.trim();
    if (!content || saving) return;
    setSaving(true);
    setFeedback("");
    try {
      const { noteId, createdAt } = await createNote(incidentId, content);
      setAdded((current) => [...current, { noteId, content, createdAt }]);
      setDraft("");
      setFeedback("메모를 저장했습니다.");
    } catch (error) {
      router.replace(`/incidents/status?state=${errorState(error)}`);
    } finally {
      setSaving(false);
    }
  }

  return <div className={css.notes}>
    <form onSubmit={submit}>
      <label htmlFor={inputId}>내부 메모</label>
      <textarea id={inputId} rows={4} value={draft} onChange={(event) => {
        setDraft(event.target.value);
        setFeedback("");
      }} placeholder="확인한 사실, 판단 근거, 다음 할 일을 남겨 주세요." />
      <div className={css.actions}>
        <small role="status">{feedback || "고객에게 표시되지 않는 검토 기록입니다."}</small>
        <button type="submit" className={styles.primary} disabled={!draft.trim() || saving}>메모 저장</button>
      </div>
    </form>
    <LiveNoteList notes={shown} />
  </div>;
}
