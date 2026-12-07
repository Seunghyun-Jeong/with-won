"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  downloadReportPdf, errorState, getEmployeeIncident, latestReport, updateReport, type ReportSection as Section,
} from "../../../employee-service";
import { Message, PageTitle, formatDateTime, useMutation, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";

export function ReportSection({ data }: { data: CaseData }) {
  const { incidentId, summary } = data;
  const router = useRouter();
  const latest = latestReport(summary.reports ?? []);
  const [sections, setSections] = useState<Section[]>();
  const [draft, setDraft] = useState<Section[]>();
  const [reason, setReason] = useState("");
  const [loadError, setLoadError] = useState("");
  const { busy, message, run, setMessage } = useMutation(data.reload);
  const reportId = latest?.reportId;

  useEffect(() => {
    if (reportId === undefined) return;
    const controller = new AbortController();
    getEmployeeIncident(incidentId, controller.signal, ["REPORTS"], reportId).then((result) => {
      try { setSections(result.reportDetail ? JSON.parse(result.reportDetail.sections) as Section[] : []); }
      catch { setSections([]); }
    }).catch((problem: unknown) => {
      if (controller.signal.aborted) return;
      if (errorState(problem) === "session") router.replace("/incidents/status?state=session");
      else setLoadError("보고서 내용을 불러오지 못했습니다.");
    });
    return () => controller.abort();
  }, [incidentId, reportId, router]);

  async function save() {
    if (!latest || !draft) return;
    const saved = await run(() => updateReport(latest.reportId, { sections: draft, reason: reason.trim(), version: summary.version }),
      "보고서를 새 버전으로 저장했습니다. 이전 버전은 이력으로 남습니다.");
    if (saved) {
      setDraft(undefined);
      setReason("");
      data.reload();
    }
  }

  async function downloadPdf() {
    if (!latest) return;
    try {
      const url = URL.createObjectURL(await downloadReportPdf(latest.reportId));
      window.open(url, "_blank", "noopener");
      setTimeout(() => URL.revokeObjectURL(url), 60_000);
    } catch {
      setMessage({ text: "PDF를 내려받지 못했습니다.", error: true });
    }
  }

  const shown = draft ?? sections;

  return <>
    <PageTitle title="AI 심사 보고서" description="지금까지의 검토 결과와 근거를 종합해 보고서 작성 업무를 줄입니다." />
    <Message message={message} />
    <section className={css.card}>
      <div className={css.cardHead}>
        <div>
          <h2>심사 보고서</h2>
          {latest && <p className={css.aiLabel}>✦ {latest.versionNo === 1 ? "AI 생성 초안" : "직원 수정본"} · Version {latest.versionNo}
            {latest.confirmedAt ? ` · 확정 ${formatDateTime(latest.confirmedAt)}` : " · 직원 검토 전"}</p>}
        </div>
        {latest && <button type="button" className={`${css.secondary} ${css.small}`} onClick={() => void downloadPdf()}>⬇ PDF</button>}
      </div>
      {!latest ? <p className={css.note}>아직 생성된 심사 보고서가 없습니다. AI 보고서 생성 작업이 끝나면 여기에 표시됩니다.</p>
        : loadError ? <p role="alert">{loadError}</p>
          : !shown ? <p role="status">보고서를 불러오는 중입니다.</p>
            : <article className={css.paper}>
              <header><h2>보이스피싱 피해구제 심사 보고서</h2><p>사건번호 {summary.incident.incidentNumber}</p></header>
              {shown.map((section, index) => <section key={`${index}-${section.heading}`}>
                <h3>{section.heading}</h3>
                {draft ? <textarea rows={4} aria-label={`${section.heading} 내용`} value={section.content}
                  onChange={(event) => setDraft((previous) => previous?.map((item, i) => i === index ? { ...item, content: event.target.value } : item))} />
                  : <p>{section.content}</p>}
              </section>)}
            </article>}
      {latest && sections && summary.permissions.canEdit && (draft ? <>
        <label className={css.field}>수정 사유
          <input value={reason} onChange={(event) => setReason(event.target.value)} placeholder="무엇을 왜 고쳤는지 남겨 주세요." /></label>
        <div className={css.actions}>
          <button type="button" className={css.secondary} disabled={busy} onClick={() => { setDraft(undefined); setReason(""); }}>취소</button>
          <button type="button" className={css.primary} disabled={busy || !reason.trim()} onClick={() => void save()}>새 버전 저장</button>
        </div>
      </> : <div className={css.actions}>
        <button type="button" className={css.primary} onClick={() => setDraft(sections.map((section) => ({ ...section })))}>보고서 수정</button>
      </div>)}
    </section>
    <p className={css.note}>보고서의 금액·거래 대조 결과는 시스템 값이며, 보고서 자체는 법적 결정서가 아닌 심사 보조자료로 취급합니다.</p>
  </>;
}
