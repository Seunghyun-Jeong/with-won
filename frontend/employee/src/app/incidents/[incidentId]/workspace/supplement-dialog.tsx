"use client";

import { useEffect, useRef, useState, type FormEvent } from "react";
import { createSupplementRequest, jobTypeLabel } from "../../../employee-service";
import { Message, useMutation, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";

const DEFAULT_DAYS = 14;
const typeLabels: Record<string, string> = { REFUND: "환급", COMPENSATION: "자율배상" };

// 백엔드는 심사 중(REVIEW)인 신청 절차에만 보완 요청을 받는다(Application.markAwaitingSupplement).
// 금감원 제출 · 결정 이후이거나 이미 보완 대기인 절차는 고를 수 없게 막아 발송 실패를 미리 막는다.
type ApplicationRow = NonNullable<CaseData["summary"]["applications"]>[number];
const isRequestable = (app: ApplicationRow) => app.status === "REVIEW";
const blockedReason = (app: ApplicationRow) => app.status === "AWAITING_SUPPLEMENT" ? "이미 보완 대기 중" : "심사 단계가 지나 요청 불가";

function dateAfter(days: number) {
  const date = new Date();
  date.setDate(date.getDate() + days);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
}

function daysUntil(value: string) {
  const [y, m, d] = value.split("-").map(Number);
  const today = new Date();
  return Math.round((Date.UTC(y, m - 1, d) - Date.UTC(today.getFullYear(), today.getMonth(), today.getDate())) / 86_400_000);
}

export function SupplementDialog({ data, onClose, onSent }: { data: CaseData; onClose: () => void; onSent: () => void }) {
  const { incidentId, summary, analysis } = data;
  const ref = useRef<HTMLDialogElement>(null);
  const idempotencyKey = useRef<string>(undefined);
  const applications = summary.applications ?? [];
  const requestable = applications.filter(isRequestable);
  const [targets, setTargets] = useState(() => new Set(requestable.map((app) => app.applicationId)));
  const [title, setTitle] = useState("");
  const [items, setItems] = useState("");
  const [message, setMessageText] = useState("");
  const [dueDate, setDueDate] = useState(() => dateAfter(DEFAULT_DAYS));
  const mutation = useMutation(data.reload);

  // 추천은 AI가 찾은 열린 불일치와 읽기에 실패한 서류다. 고객에게 무엇을 요구할지는 직원이 정한다(직원-8).
  const suggestions = [
    ...(analysis?.discrepancies.filter((item) => item.reviewStatus === "OPEN").map((item) => item.aiValue) ?? []),
    ...(analysis?.jobs.filter((job) => job.jobStatus === "FAILED" && job.evidenceVersionId !== null)
      .map((job) => `${jobTypeLabel(job.jobType)} 실패${job.failureReason ? `: ${job.failureReason}` : ""}`) ?? []),
  ];

  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);

  function toggle(applicationId: number) {
    setTargets((previous) => {
      const next = new Set(previous);
      if (next.has(applicationId)) next.delete(applicationId); else next.add(applicationId);
      return next;
    });
    idempotencyKey.current = undefined;
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    idempotencyKey.current ??= crypto.randomUUID();
    const key = idempotencyKey.current;
    const sent = await mutation.run(() => createSupplementRequest(incidentId, key, {
      applicationIds: [...targets], title: title.trim(), message: message.trim(),
      requestedItems: items.split(",").map((item) => item.trim()).filter(Boolean),
      dueDate, version: summary.version,
    }), "보완 요청을 발송했습니다.");
    if (sent) onSent();
    else idempotencyKey.current = undefined;
  }

  const ready = targets.size > 0 && title.trim() && message.trim() && dueDate && daysUntil(dueDate) >= 0;

  return <dialog ref={ref} className={css.dialog} aria-labelledby="supplement-title" onCancel={(event) => { event.preventDefault(); onClose(); }}>
    <form onSubmit={(event) => void submit(event)}>
      <div className={css.dialogHead}>
        <h2 id="supplement-title">보완 요청 작성</h2>
        <button type="button" aria-label="닫기" onClick={onClose}>×</button>
      </div>
      <Message message={mutation.message} />
      <div className={css.field}>대상 신청 절차
        <div className={css.checkRow}>
          {applications.map((app) => <label key={app.applicationId}>
            <input type="checkbox" checked={targets.has(app.applicationId)} disabled={!isRequestable(app)}
              onChange={() => toggle(app.applicationId)} />
            {typeLabels[app.applicationType] ?? app.applicationType}
            {!isRequestable(app) && <small> ({blockedReason(app)})</small>}
          </label>)}
        </div>
        {requestable.length === 0 && <p className={css.note}>지금 보완 요청을 보낼 수 있는 신청 절차가 없습니다. 심사 중인 절차에만 요청할 수 있습니다.</p>}
      </div>
      {suggestions.length > 0 && <div className={css.suggestBox}>
        <h3>✦ AI 추천 보완 항목</h3>
        <ul>{suggestions.map((text) => <li key={text}>{text}</li>)}</ul>
      </div>}
      <label className={css.field}>요청 제목
        <input value={title} onChange={(event) => setTitle(event.target.value)} placeholder="예: 피해 금액 확인을 위한 추가 자료 요청" required />
      </label>
      <label className={css.field}>요청 자료 (쉼표로 구분)
        <input value={items} onChange={(event) => setItems(event.target.value)} placeholder="예: 이체확인증 원본, 통화 녹음" />
      </label>
      <label className={css.field}>고객에게 전달할 내용
        <textarea rows={4} value={message} onChange={(event) => setMessageText(event.target.value)} required
          placeholder="고객 화면에 그대로 보이는 안내문입니다." />
      </label>
      <label className={css.field}>보완 요청 기한
        <input type="date" value={dueDate} min={dateAfter(0)} onChange={(event) => setDueDate(event.target.value)} required />
        {dueDate && <small>{dueDate.replaceAll("-", ".")} ({daysUntil(dueDate)}일)</small>}
      </label>
      <div className={css.actions}>
        <button type="button" className={css.secondary} onClick={onClose}>취소</button>
        <button type="submit" className={css.primary} disabled={!ready || mutation.busy}>검토 완료 및 발송</button>
      </div>
    </form>
  </dialog>;
}