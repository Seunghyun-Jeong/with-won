"use client";

import { useRef, useState } from "react";
import { useRouter } from "next/navigation";
import {
  conflictMessage, createSupplementRequest, documentTypeLabel, EmployeeApiError, errorState, type IncidentSummary,
} from "../../../employee-service";
import styles from "../../../page.module.css";
import work from "../../workspace.module.css";
import css from "./case-workspace.module.css";

export function SupplementSection({ incidentId, summary, onReload }: {
  incidentId: string; summary: IncidentSummary; onReload: () => void;
}) {
  const router = useRouter();
  const applications = summary.applications ?? [];
  const [targets, setTargets] = useState<Set<number>>(new Set());
  const [title, setTitle] = useState("");
  const [message, setMessageText] = useState("");
  const [itemsText, setItemsText] = useState("");
  const [dueDate, setDueDate] = useState("");
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState("");
  const idempotency = useRef<string>(undefined);

  function toggle(applicationId: number) {
    setTargets((prev) => {
      const next = new Set(prev);
      if (next.has(applicationId)) next.delete(applicationId); else next.add(applicationId);
      return next;
    });
  }

  async function submit() {
    if (busy || targets.size === 0 || !title.trim() || !message.trim()) return;
    setBusy(true);
    setStatus("");
    idempotency.current ??= crypto.randomUUID();
    try {
      await createSupplementRequest(incidentId, idempotency.current, {
        applicationIds: [...targets], title: title.trim(), message: message.trim(),
        requestedItems: itemsText.split(",").map((item) => item.trim()).filter(Boolean),
        dueDate: dueDate || undefined, version: summary.version,
      });
      setStatus("보완 요청을 발송했습니다.");
      idempotency.current = undefined;
      setTitle(""); setMessageText(""); setItemsText(""); setDueDate(""); setTargets(new Set());
      onReload();
    } catch (problem) {
      if (problem instanceof EmployeeApiError && problem.status === 409) { setStatus(conflictMessage); onReload(); }
      else if (errorState(problem) !== "error") router.replace(`/incidents/status?state=${errorState(problem)}`);
      else setStatus("보완 요청을 발송하지 못했습니다.");
    } finally { setBusy(false); }
  }

  return <>
    {status && <p role="status">{status}</p>}
    <section className={work.panel}>
      <h2>보완 요청 작성</h2>
      <fieldset className={css.field}>
        <legend>대상 신청 절차</legend>
        {applications.length === 0 ? <p>신청 절차가 없습니다.</p> : applications.map((app) => <label key={app.applicationId} style={{ display: "block" }}>
          <input type="checkbox" checked={targets.has(app.applicationId)} onChange={() => toggle(app.applicationId)} />
          {app.applicationType === "REFUND" ? "환급" : "자율배상"} ({app.status})
        </label>)}
      </fieldset>
      <label className={css.field}>요청 제목
        <input value={title} onChange={(event) => setTitle(event.target.value)} /></label>
      <label className={css.field}>요청 자료(쉼표로 구분)
        <input value={itemsText} onChange={(event) => setItemsText(event.target.value)} placeholder="이체확인증 원본, 통화 녹음" /></label>
      <label className={css.field}>고객에게 전달할 내용
        <textarea rows={4} value={message} onChange={(event) => setMessageText(event.target.value)} /></label>
      <label className={css.field}>보완 요청 기한(미지정 시 14일)
        <input type="date" value={dueDate} onChange={(event) => setDueDate(event.target.value)} /></label>
      <div className={styles.actions}>
        <button className={styles.primary} type="button" disabled={busy || targets.size === 0 || !title.trim() || !message.trim()}
          onClick={() => void submit()}>검토 완료 및 발송</button>
      </div>
    </section>
    <section className={work.panel}>
      <h2>보완 요청 이력</h2>
      {(summary.supplementRequests ?? []).length === 0 ? <p>아직 발송된 보완 요청이 없습니다.</p> : summary.supplementRequests!.map((request) => <div key={request.requestId} className={work.infoCard}>
        <strong>{request.status} · {[request.refundTarget && "환급", request.compensationTarget && "자율배상"].filter(Boolean).join("·")}</strong>
        <p>{request.message}</p>
        <p>요청 자료: {request.requestedItems.join(", ") || "—"} · 기한 {request.dueAt?.replace("T", " ") ?? "—"}</p>
        {request.responses.map((response) => <div key={response.responseId}>
          <p>재제출 {response.submittedAt.replace("T", " ")}{response.message && ` · ${response.message}`}</p>
          <ul>{response.evidenceFiles.map((file) => <li key={file.evidenceVersionId}>{documentTypeLabel(file.documentType)} · {file.fileName}</li>)}</ul>
        </div>)}
      </div>)}
    </section>
  </>;
}
