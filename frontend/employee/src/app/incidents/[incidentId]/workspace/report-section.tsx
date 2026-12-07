"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  conflictMessage, downloadReportPdf, EmployeeApiError, errorState, getEmployeeIncident, latestReport,
  updateReport, type IncidentSummary, type ReportSection as Section,
} from "../../../employee-service";
import styles from "../../../page.module.css";
import work from "../../workspace.module.css";
import css from "./case-workspace.module.css";

export function ReportSection({ summary, onReload }: { summary: IncidentSummary; onReload: () => void }) {
  const router = useRouter();
  const reports = summary.reports ?? [];
  const latest = latestReport(reports);
  const [sections, setSections] = useState<Section[]>();
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (!latest) return;
    const controller = new AbortController();
    getEmployeeIncident(String(summary.incident.incidentId), controller.signal, ["REPORTS"], latest.reportId)
      .then((result) => {
        try { setSections(result.reportDetail ? JSON.parse(result.reportDetail.sections) as Section[] : []); }
        catch { setSections([]); }
      })
      .catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        const state = errorState(problem);
        if (state !== "error") router.replace(`/incidents/status?state=${state}`);
      });
    return () => controller.abort();
  }, [summary.incident.incidentId, latest, router]);

  function updateSection(index: number, content: string) {
    setSections((prev) => prev?.map((section, i) => i === index ? { ...section, content } : section));
  }

  async function save() {
    if (!latest || !sections || busy || !reason.trim()) return;
    setBusy(true);
    setMessage("");
    try {
      await updateReport(latest.reportId, { sections, reason: reason.trim(), version: summary.version });
      setMessage("보고서를 저장했습니다.");
      setReason("");
      onReload();
    } catch (problem) {
      if (problem instanceof EmployeeApiError && problem.status === 409) { setMessage(conflictMessage); onReload(); }
      else setMessage("보고서를 저장하지 못했습니다.");
    } finally { setBusy(false); }
  }

  async function downloadPdf() {
    if (!latest) return;
    const blob = await downloadReportPdf(latest.reportId);
    const url = URL.createObjectURL(blob);
    window.open(url, "_blank");
    setTimeout(() => URL.revokeObjectURL(url), 60_000);
  }

  if (!latest) return <p>아직 생성된 심사 보고서가 없습니다.</p>;

  return <>
    {message && <p role="status">{message}</p>}
    <section className={work.panel}>
      <header className={css.row} style={{ justifyContent: "space-between" }}>
        <h2>심사 보고서 · v{latest.versionNo}</h2>
        <button className={styles.button} type="button" onClick={() => void downloadPdf()}>PDF</button>
      </header>
      {!sections ? <p role="status">불러오는 중입니다.</p> : sections.map((section, index) => <label key={section.heading} className={css.field}>
        <strong>{section.heading}</strong>
        <textarea rows={4} value={section.content} onChange={(event) => updateSection(index, event.target.value)} />
      </label>)}
      <label className={css.field}>수정 사유
        <textarea rows={2} value={reason} onChange={(event) => setReason(event.target.value)} /></label>
      <div className={styles.actions}>
        <button className={styles.primary} type="button" disabled={busy || !reason.trim()} onClick={() => void save()}>보고서 수정 저장</button>
      </div>
    </section>
  </>;
}
