"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { analysisHref, analysisScreens, type AnalysisScreen } from "../../analysis-routes";
import { documentTypeLabel, employeeRequest, type CustomerConfirmation, errorState, getEmployeeIncident, getIncidentAnalysis, jobTypeLabel, type IncidentAnalysis } from "../../employee-service";
import styles from "../../page.module.css";
import { ActionLink, InfoCard, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { LiveSecurity } from "./live-security";
import { DiscrepancyList, FraudTypeLine, SummarySentences, TimelineList } from "./analysis-findings";
import css from "./review.module.css";

export type ReviewData = {
  evidenceFiles: { evidenceFileId: number; documentType: string | null; classificationSource: string | null; evidenceVersionId: number; fileName: string; mimeType: string; customerConfirmation: CustomerConfirmation | null }[];
  classifications: { evidenceFileId: number; suggestedType: string; reason: string | null; decided: boolean }[];
};
export const jobLabels: Record<string, string> = { QUEUED: "대기", RUNNING: "분석 중", DONE: "완료", FAILED: "실패" };

// 분석 화면들이 같이 쓰는 로딩. reload를 부르면 다시 읽고, revision은 호출한 쪽이 함께 다시 읽을 자료의 기준이다.
export function useAnalysisData(incidentId: string, enabled: boolean) {
  const router = useRouter();
  const [result, setResult] = useState<{ analysis: IncidentAnalysis; documents: ReviewData }>();
  const [revision, setRevision] = useState(0);
  const [error, setError] = useState("");

  useEffect(() => {
    if (!enabled) return;
    const controller = new AbortController();
    const incident = `employee/incidents/${encodeURIComponent(incidentId)}`;
    Promise.all([
      getIncidentAnalysis(incidentId, controller.signal),
      employeeRequest<ReviewData>(incident + "/review-data", { signal: controller.signal }),
    ]).then(([analysis, documents]) => {
      setError("");
      setResult({ analysis, documents });
    }).catch((problem: unknown) => {
      if (controller.signal.aborted) return;
      const state = errorState(problem);
      if (state !== "error") router.replace(`/incidents/status?state=${state}`);
      else setError("분석 정보를 불러오지 못했습니다.");
    });
    return () => controller.abort();
  }, [incidentId, revision, router, enabled]);

  return { result, error, revision, reload: () => setRevision((value) => value + 1) };
}

// 사건 version과 편집 권한은 EMP-03에서만 받는다. revision이 바뀌면(분석 정보를 다시 읽을 때) 같이 다시 읽는다.
export function useIncidentVersion(incidentId: string, revision: number) {
  const router = useRouter();
  const [incident, setIncident] = useState<{ version: number; canEdit: boolean }>();
  useEffect(() => {
    const controller = new AbortController();
    getEmployeeIncident(incidentId, controller.signal, []).then(({ version, permissions }) =>
      setIncident({ version, canEdit: permissions.canEdit })).catch((problem: unknown) => {
      if (!controller.signal.aborted) router.replace(`/incidents/status?state=${errorState(problem)}`);
    });
    return () => controller.abort();
  }, [incidentId, revision, router]);
  return [incident, setIncident] as const;
}

export function LiveAnalysis({ incidentId, screen }: { incidentId: string; screen: AnalysisScreen }) {
  const supported = ["overview", "history", "security"].includes(screen);
  const { result, error } = useAnalysisData(incidentId, supported);

  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail="AI 검토" title={analysisScreens[screen].title}>
      <div className={css.smallActions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>
        {screen !== "overview" && <ActionLink href={analysisHref(incidentId)}>AI 자료 분석</ActionLink>}</div>
    </WorkspaceTitle>
    {error && <p role="alert">{error}</p>}
    {supported && result ? screen === "security" ? <LiveSecurity events={result.analysis.bankSecurityEvents} /> : <>
      <div className={work.columns}>
        <section className={work.panel}>
          <h2>{screen === "history" ? "분석 버전" : "분석 상태"}</h2>
          {screen === "history" ? result.analysis.versions.map((version) => <InfoCard key={version.analysisVersionId}
            label={`R-${String(version.versionNo).padStart(3, "0")} · ${jobTypeLabel(version.jobType)}`} description={version.createdAt.replace("T", " ")} />)
            : result.analysis.jobs.map((job) => <div className={work.infoCard} key={job.jobId}>
              <div className={css.rowBetween}><strong>{jobTypeLabel(job.jobType)} · {jobLabels[job.jobStatus] ?? job.jobStatus}</strong></div>
              {job.failureReason && <p>{job.failureReason}</p>}
            </div>)}
        </section>
        <section className={work.panel}>
          <h2>증빙 자료</h2>
          {result.documents.evidenceFiles.map((file) => <InfoCard key={file.evidenceFileId} label={file.documentType ? documentTypeLabel(file.documentType) : "미분류 증빙"}
            description={`증빙 버전 ${file.evidenceVersionId}`} />)}
        </section>
      </div>
      {screen === "overview" && <>
        <section className={work.panel}><h2>사건 요약</h2><FraudTypeLine fraudType={result.analysis.fraudType} /><SummarySentences summary={result.analysis.summary} /></section>
        <div className={work.columns}>
          <section className={work.panel}><h2>사건 타임라인</h2><TimelineList events={result.analysis.events} incidentId={incidentId} /></section>
          <section className={work.panel}><h2>확인 필요 항목</h2><DiscrepancyList items={result.analysis.discrepancies} /></section>
        </div>
      </>}
      <div className={styles.actions}><ActionLink href={analysisHref(incidentId, "reanalysis")}>AI 재분석</ActionLink>
        <ActionLink href={analysisHref(incidentId, "approval")}>근거 검토·승인</ActionLink>
        <ActionLink href={analysisHref(incidentId, "history")}>AI 분석 변경 이력</ActionLink><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}#analysis-timeline`}>사건 타임라인</ActionLink></div>
    </> : supported ? !error && <p role="status">분석 정보를 불러오는 중입니다.</p> :
      <p>현재 사건의 이 화면에 표시할 검토 자료가 없습니다.</p>}
  </main>;
}
