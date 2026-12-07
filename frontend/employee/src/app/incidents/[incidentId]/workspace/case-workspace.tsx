"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { assignEmployeeIncident, errorState, getEmployeeIncident, type IncidentAnalysis, type IncidentSummary } from "../../../employee-service";
import { useAnalysisData } from "../../review-ui/live-analysis";
import { AnalysisSection, reviewStatusLabels } from "./analysis-section";
import { setCaseNumber } from "./case-number-store";
import { caseSectionHref, parseCaseSection } from "./case-sections";
import { EvidenceSection } from "./evidence-section";
import { ReportSection } from "./report-section";
import { ReviewSection } from "./review-section";
import { SupplementDialog } from "./supplement-dialog";
import { SupplementSection } from "./supplements-section";
import { TimelineSection } from "./timeline-section";
import { TransactionSection } from "./transactions-section";
import { applicationOf, Badge, type CaseData, type Tone } from "./workspace-shared";
import css from "./case-workspace.module.css";

function analysisBadge(analysis?: IncidentAnalysis): { label: string; tone: Tone } | undefined {
  if (!analysis) return undefined;
  const statuses = analysis.jobs.map((job) => job.jobStatus);
  if (!statuses.length) return { label: "AI 분석 전", tone: "gray" };
  if (statuses.some((status) => status === "QUEUED" || status === "RUNNING")) return { label: "AI 분석 중", tone: "amber" };
  if (statuses.every((status) => status === "FAILED")) return { label: "AI 분석 실패", tone: "red" };
  return { label: statuses.includes("FAILED") ? "AI 분석 일부 실패" : "AI 분석 완료", tone: statuses.includes("FAILED") ? "amber" : "green" };
}

function procedureOf(summary: IncidentSummary) {
  const refund = applicationOf(summary, "REFUND");
  const compensation = applicationOf(summary, "COMPENSATION");
  if (refund && compensation) return "환급 · 자율배상 동시 신청";
  return refund ? "환급" : compensation ? "자율배상" : "—";
}

function useCaseSummary(incidentId: string) {
  const router = useRouter();
  const [summary, setSummary] = useState<IncidentSummary>();
  const [error, setError] = useState("");
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    getEmployeeIncident(incidentId, controller.signal, ["APPLICATION_VERSIONS", "SUPPLEMENTS", "REPORTS", "DECISIONS"])
      .then((result) => {
        setSummary(result);
        setError("");
        setCaseNumber(incidentId, result.incident.incidentNumber);
      })
      .catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        const state = errorState(problem);
        if (state === "session") router.replace("/incidents/status?state=session");
        else setError(state === "access" ? "이 사건을 볼 권한이 없습니다." : "사건 정보를 불러오지 못했습니다.");
      });
    return () => controller.abort();
  }, [incidentId, revision, router]);

  return { summary, error, reload: useCallback(() => setRevision((value) => value + 1), []) };
}

function NotAssigned({ summary, onAssigned }: { summary: IncidentSummary; onAssigned: () => void }) {
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const id = String(summary.incident.incidentId);
  const assignee = summary.assignment?.assignedEmployeeName;

  async function assign() {
    setBusy(true);
    setError("");
    try {
      await assignEmployeeIncident(id);
      onAssigned();
    } catch (problem) {
      if (errorState(problem) === "session") router.replace("/incidents/status?state=session");
      else setError("담당 배정에 실패했습니다. 다른 직원이 먼저 담당했을 수 있습니다.");
    } finally {
      setBusy(false);
    }
  }

  return <section className={css.card}>
    <h2 className={css.sectionTitle}>{assignee ? `${assignee} 님이 담당하는 사건입니다` : "아직 담당자가 없는 사건입니다"}</h2>
    <p className={css.note}>고객 정보, 증빙 원본, AI 분석과 심사 기록은 담당 직원만 볼 수 있습니다(직원-14).</p>
    {error && <p role="alert">{error}</p>}
    <div className={css.actions} style={{ justifyContent: "flex-start" }}>
      {assignee
        ? <Link className={css.outline} href={`/incidents/${id}/access-request?case=${encodeURIComponent(summary.incident.incidentNumber)}`}>열람 권한 요청</Link>
        : <button type="button" className={css.primary} disabled={busy} onClick={() => void assign()}>담당하기</button>}
      <Link className={css.secondary} href="/">사건 목록으로</Link>
    </div>
  </section>;
}

export function CaseWorkspace({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const section = parseCaseSection(useSearchParams().get("section"));
  const { summary, error, reload: reloadSummary } = useCaseSummary(incidentId);
  const assigned = summary?.permissions.assignedToMe ?? false;
  const { result, error: analysisError, reload: reloadAnalysis } = useAnalysisData(incidentId, assigned);
  const [supplementOpen, setSupplementOpen] = useState(false);

  const reload = useCallback(() => { reloadSummary(); reloadAnalysis(); }, [reloadSummary, reloadAnalysis]);
  const badge = analysisBadge(result?.analysis);
  const version = summary?.analysisSummary;

  const data: CaseData | undefined = summary && {
    incidentId, summary, analysis: result?.analysis, documents: result?.documents, analysisError, reload,
    openSupplement: () => setSupplementOpen(true),
  };

  return <main className={css.page}>
    <nav className={css.crumb} aria-label="위치"><Link href="/">사건 관리</Link> / {summary?.incident.incidentNumber ?? "…"}</nav>
    {error && <p role="alert" className={css.message} data-tone="error">{error}</p>}
    {summary && <section className={css.caseCard} aria-label="사건 정보">
      <div className={css.caseCell}><p>사건번호</p><strong>{summary.incident.incidentNumber}</strong></div>
      <div className={css.caseCell}><p>고객</p><strong>{summary.customerProfile ? `${summary.customerProfile.name} 고객 피해 사건` : "—"}</strong></div>
      <div className={css.caseCell}><p>신청 절차</p><strong>{assigned ? procedureOf(summary) : "—"}</strong></div>
      <div className={css.caseCell}><p>담당자</p><strong>
        {summary.assignment?.assignedEmployeeName ?? (assigned ? "나" : "미배정")}
        {assigned && <Badge tone="green">내 담당 사건</Badge>}
      </strong></div>
      {assigned && <div className={css.caseStatus}>
        {badge && <Badge tone={badge.tone}>{badge.label}</Badge>}
        <small>{version ? `분석 v${version.versionNo} · ${reviewStatusLabels[version.reviewStatus] ?? version.reviewStatus}` : "분석 결과 없음"}</small>
      </div>}
    </section>}
    {!summary ? !error && <p role="status">사건 정보를 불러오는 중입니다.</p>
      : !assigned ? <NotAssigned summary={summary} onAssigned={reload} />
        : data && <>
          {section === "analysis" && <AnalysisSection data={data} />}
          {section === "timeline" && <TimelineSection data={data} />}
          {section === "evidence" && <EvidenceSection data={data} />}
          {section === "transactions" && <TransactionSection data={data} />}
          {section === "supplements" && <SupplementSection data={data} />}
          {(section === "refund" || section === "compensation") && <ReviewSection data={data} tab={section} />}
          {section === "report" && <ReportSection data={data} />}
          {supplementOpen && <SupplementDialog data={data} onClose={() => setSupplementOpen(false)} onSent={() => {
            setSupplementOpen(false);
            reload();
            router.replace(caseSectionHref(incidentId, "supplements"), { scroll: false });
          }} />}
        </>}
  </main>;
}
