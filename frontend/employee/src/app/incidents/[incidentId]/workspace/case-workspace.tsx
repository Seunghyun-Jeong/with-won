"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import {
  errorState, getEmployeeIncident, getIncidentAnalysis, jobTypeLabel,
  type IncidentAnalysis, type IncidentSummary,
} from "../../../employee-service";
import styles from "../../../page.module.css";
import work from "../../workspace.module.css";
import { WorkspaceTitle } from "../../workspace";
import {
  ClassificationRow, DiscrepancyRow, TimelineForm, useReviewScreen,
} from "../../review-ui/live-review-actions";
import { SummarySentences, TimelineList } from "../../review-ui/analysis-findings";
import { LiveEvidence, LiveIdentityCompare } from "../live-evidence";
import { TransactionSection } from "./transactions-section";
import { RefundSection } from "./refund-section";
import { CompensationSection } from "./compensation-section";
import { SupplementSection } from "./supplements-section";
import { ReportSection } from "./report-section";
import css from "./case-workspace.module.css";

const sections = [
  { key: "analysis", label: "AI 분석 종합" },
  { key: "timeline", label: "사건 타임라인" },
  { key: "evidence", label: "증빙자료 검토" },
  { key: "transactions", label: "피해 거래 대조" },
  { key: "supplements", label: "보완 요청 및 이력" },
  { key: "refund", label: "환급 심사" },
  { key: "compensation", label: "자율배상 심사" },
  { key: "report", label: "심사 보고서" },
] as const;
type SectionKey = (typeof sections)[number]["key"];
const sectionKeys = sections.map((section) => section.key);

function isSectionKey(value: string | null): value is SectionKey {
  return !!value && (sectionKeys as string[]).includes(value);
}

function useCaseSummary(incidentId: string) {
  const router = useRouter();
  const [summary, setSummary] = useState<IncidentSummary>();
  const [error, setError] = useState("");
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    getEmployeeIncident(incidentId, controller.signal, ["NOTES", "APPLICATION_VERSIONS", "SUPPLEMENTS", "REPORTS"])
      .then((result) => { setSummary(result); setError(""); })
      .catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        const state = errorState(problem);
        if (state !== "error") router.replace(`/incidents/status?state=${state}`);
        else setError("사건 정보를 불러오지 못했습니다.");
      });
    return () => controller.abort();
  }, [incidentId, revision, router]);

  return { summary, error, reload: useCallback(() => setRevision((value) => value + 1), []) };
}

function useAnalysis(incidentId: string) {
  const router = useRouter();
  const [analysis, setAnalysis] = useState<IncidentAnalysis>();
  const [error, setError] = useState("");
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    getIncidentAnalysis(incidentId, controller.signal)
      .then((result) => { setAnalysis(result); setError(""); })
      .catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        const state = errorState(problem);
        if (state !== "error") router.replace(`/incidents/status?state=${state}`);
        else setError("AI 분석 정보를 불러오지 못했습니다.");
      });
    return () => controller.abort();
  }, [incidentId, revision, router]);

  return { analysis, error, reload: useCallback(() => setRevision((value) => value + 1), []) };
}

const jobLabels: Record<string, string> = { QUEUED: "대기", RUNNING: "분석 중", DONE: "완료", FAILED: "실패" };

function AnalysisSection({ incidentId, analysis, error }: { incidentId: string; analysis?: IncidentAnalysis; error: string }) {
  if (error) return <p role="alert">{error}</p>;
  if (!analysis) return <p role="status">AI 분석 결과를 불러오는 중입니다.</p>;
  return <>
    <section className={work.panel}>
      <h2>신고 피해액 · 제출 증빙</h2>
      <div className={css.row}>
        {analysis.jobs.map((job) => <span key={job.jobId} className={css.badge}>{jobTypeLabel(job.jobType)} · {jobLabels[job.jobStatus] ?? job.jobStatus}</span>)}
      </div>
    </section>
    <section className={`${work.panel}`}>
      <h2>AI 핵심 요약</h2>
      <SummarySentences summary={analysis.summary} incidentId={incidentId} />
    </section>
    <div className={work.columns}>
      <section className={work.panel}><h2>주요 발견 사항</h2><TimelineList events={analysis.events} incidentId={incidentId} /></section>
      <section className={work.panel}><h2>직원 확인 필요</h2>
        {analysis.discrepancies.length === 0 ? <p>확인 필요 항목이 없습니다.</p> : analysis.discrepancies.map((item) =>
          <div key={item.discrepancyId} className={work.infoCard}><strong>{item.aiValue}</strong><p>{item.reviewStatus === "RESOLVED" ? `확정값 ${item.confirmedValue}` : "확인 전"}</p></div>)}
      </section>
    </div>
  </>;
}

function TimelineSection({ incidentId }: { incidentId: string }) {
  const screen = useReviewScreen(incidentId);
  const [mode, setMode] = useState<{ kind: "add" } | { kind: "update"; event: IncidentAnalysis["events"][number] } | { kind: "exclude"; event: IncidentAnalysis["events"][number] }>();
  const { result, incident, busy, message, loadError } = screen;
  const shown = result?.analysis.events.filter((event) => !event.excluded) ?? [];

  async function submit(body: Parameters<typeof screen.save>[0]) {
    if (body.reviewType !== "TIMELINE") return;
    const done = { ADD: "항목을 추가했습니다.", UPDATE: "항목을 수정했습니다.", EXCLUDE: "항목을 제외했습니다." }[body.action];
    if (await screen.save(body, done)) setMode(undefined);
  }

  return <>
    {(message || loadError) && <p role="status">{message || loadError}</p>}
    <section className={work.panel}>
      <h2>사건 타임라인</h2>
      {incident && !incident.canEdit && <p>담당 직원만 고칠 수 있습니다.</p>}
      {!result ? <p role="status">불러오는 중입니다.</p> : shown.length === 0 ? <p>표시할 타임라인이 없습니다.</p> : shown.map((event) =>
        <div className={work.infoCard} key={event.id}>
          <div className={css.row}>
            <span><time>{event.occurredAt ?? "시각 불명"}</time> {event.description}</span>
            {incident?.canEdit && <span className={css.row}>
              <button className={styles.button} type="button" disabled={busy} onClick={() => setMode({ kind: "update", event })}>수정</button>
              <button className={styles.button} type="button" disabled={busy} onClick={() => setMode({ kind: "exclude", event })}>제외</button>
            </span>}
          </div>
          {mode && mode.kind !== "add" && mode.event.id === event.id &&
            <TimelineForm key={`${mode.kind}-${event.id}`} mode={mode} busy={busy} onSubmit={(body) => void submit(body)} onCancel={() => setMode(undefined)} />}
        </div>)}
    </section>
    {incident?.canEdit && <section className={work.panel}>
      <h2>이벤트 추가</h2>
      {mode?.kind === "add" ? <TimelineForm mode={mode} busy={busy} onSubmit={(body) => void submit(body)} onCancel={() => setMode(undefined)} />
        : <button className={styles.button} type="button" disabled={busy} onClick={() => setMode({ kind: "add" })}>이벤트 추가</button>}
    </section>}
  </>;
}

function EvidenceSection({ incidentId }: { incidentId: string }) {
  const screen = useReviewScreen(incidentId);
  const { result, incident, busy, message, loadError } = screen;
  const files = result?.documents.evidenceFiles ?? [];
  const [identityOpen, setIdentityOpen] = useState(false);

  return <>
    {(message || loadError) && <p role="status">{message || loadError}</p>}
    <section className={work.panel}>
      <header className={css.row} style={{ justifyContent: "space-between" }}>
        <h2>증빙자료 및 서류 검토</h2>
        <button className={styles.button} type="button" onClick={() => setIdentityOpen(true)}>신분증 대조</button>
      </header>
      <table className={css.table}>
        <thead><tr><th>자료</th><th>파일</th><th>열람</th></tr></thead>
        <tbody><LiveEvidence incidentId={incidentId} /></tbody>
      </table>
    </section>
    <section className={work.panel}>
      <h2>증빙 분류</h2>
      {incident && !incident.canEdit && <p>담당 직원만 고칠 수 있습니다.</p>}
      {files.length === 0 ? <p>등록된 증빙 자료가 없습니다.</p> : files.map((file) =>
        <ClassificationRow key={`${file.evidenceFileId}-${file.documentType}`} file={file}
          suggestion={result?.documents.classifications.find((item) => item.evidenceFileId === file.evidenceFileId)}
          canEdit={incident?.canEdit ?? false} busy={busy} onSave={(body) => screen.save(body, "분류를 변경했습니다.")} />)}
    </section>
    <section className={work.panel}>
      <h2>증빙 불일치 확정</h2>
      {(result?.analysis.discrepancies ?? []).length === 0 ? <p>확인 필요 항목이 없습니다.</p> : result!.analysis.discrepancies.map((item) =>
        <DiscrepancyRow key={`${item.discrepancyId}-${item.reviewStatus}-${item.confirmedValue}`} item={item}
          canEdit={incident?.canEdit ?? false} busy={busy} onSave={(body) => screen.save(body, "불일치를 확정했습니다.")} />)}
    </section>
    {identityOpen && <LiveIdentityCompare incidentId={incidentId} onClose={() => setIdentityOpen(false)} />}
  </>;
}

export function CaseWorkspace({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const searchParams = useSearchParams();
  const requested = searchParams.get("section");
  const [section, setSection] = useState<SectionKey>(isSectionKey(requested) ? requested : "analysis");
  const { summary, error: summaryError, reload: reloadSummary } = useCaseSummary(incidentId);
  const { analysis, error: analysisError } = useAnalysis(incidentId);

  function go(next: SectionKey) {
    setSection(next);
    router.replace(`/incidents/${encodeURIComponent(incidentId)}?section=${next}`, { scroll: false });
  }

  const refundApp = summary?.applications?.find((app) => app.applicationType === "REFUND");
  const compensationApp = summary?.applications?.find((app) => app.applicationType === "COMPENSATION");

  return <main className={`${styles.main}`}>
    <WorkspaceTitle trail={<><Link href="/incidents/mine">사건 목록</Link><span> ›　{summary?.incident.incidentNumber ?? incidentId}</span></>}
      title="통합 사건 상세" description="AI가 정리한 사실과 근거를 바탕으로 직원이 최종 심사합니다." />
    {summaryError && <p role="alert">{summaryError}</p>}
    {summary && <section className={css.meta}>
      <div><p>사건번호</p><strong>{summary.incident.incidentNumber}</strong>{summary.permissions.assignedToMe && <span className={css.badge}>내 담당 사건</span>}</div>
      <div><p>상태</p><strong>{summary.incident.status}</strong></div>
      <div><p>신고 피해액</p><strong>{summary.damageSummary ? `${summary.damageSummary.claimedAmount.toLocaleString()}원` : "—"}</strong></div>
      <div><p>확정 피해액</p><strong>{summary.damageSummary ? `${summary.damageSummary.confirmedAmount.toLocaleString()}원` : "—"}</strong></div>
      <div><p>담당자 권한</p><strong>{summary.permissions.canEdit ? "수정 가능" : "조회만 가능"}</strong></div>
    </section>}
    <div className={css.layout}>
      <nav className={css.nav} aria-label="사건 내부 메뉴">
        {sections.map((item) => <button key={item.key} type="button" data-active={section === item.key} onClick={() => go(item.key)}>{item.label}</button>)}
      </nav>
      <div className={css.content}>
        {section === "analysis" && <AnalysisSection incidentId={incidentId} analysis={analysis} error={analysisError} />}
        {section === "timeline" && <TimelineSection incidentId={incidentId} />}
        {section === "evidence" && <EvidenceSection incidentId={incidentId} />}
        {section === "transactions" && summary && <TransactionSection incidentId={incidentId} version={summary.version} onReload={reloadSummary} />}
        {section === "supplements" && summary && <SupplementSection incidentId={incidentId} summary={summary} onReload={reloadSummary} />}
        {section === "refund" && summary && <RefundSection incidentId={incidentId} summary={summary} application={refundApp} onReload={reloadSummary} />}
        {section === "compensation" && summary && <CompensationSection summary={summary} application={compensationApp} onReload={reloadSummary} />}
        {section === "report" && summary && <ReportSection summary={summary} onReload={reloadSummary} />}
        {!summary && section !== "analysis" && section !== "timeline" && section !== "evidence" && <p role="status">사건 정보를 불러오는 중입니다.</p>}
      </div>
    </div>
  </main>;
}
