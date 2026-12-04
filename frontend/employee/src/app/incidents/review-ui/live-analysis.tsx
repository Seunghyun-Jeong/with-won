"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { analysisHref, analysisScreens, type AnalysisScreen } from "../../analysis-routes";
import { employeeRequest, errorState, getIncidentAnalysis, type IncidentAnalysis } from "../../employee-service";
import styles from "../../page.module.css";
import { ActionLink, InfoCard, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { DiscrepancyList, SummarySentences, TimelineList } from "./analysis-findings";
import css from "./review.module.css";

type ReviewData = { evidenceFiles: { evidenceFileId: number; documentType: string | null; evidenceVersionId: number }[] };
const jobLabels: Record<string, string> = { QUEUED: "대기", RUNNING: "분석 중", DONE: "완료", FAILED: "실패" };

export function LiveAnalysis({ incidentId, screen }: { incidentId: string; screen: AnalysisScreen }) {
  const router = useRouter();
  const [result, setResult] = useState<{ analysis: IncidentAnalysis; documents: ReviewData }>();
  const [revision, setRevision] = useState(0);
  const [retrying, setRetrying] = useState<number>();
  const [error, setError] = useState("");
  const incident = `employee/incidents/${encodeURIComponent(incidentId)}`;
  const supported = ["overview", "reanalysis", "history", "timeline"].includes(screen);

  useEffect(() => {
    if (!supported) return;
    const controller = new AbortController();
    Promise.all([
      getIncidentAnalysis(incidentId, controller.signal),
      employeeRequest<ReviewData>(incident + "/review-data", { signal: controller.signal }),
    ]).then(([analysis, documents]) => setResult({ analysis, documents }))
      .catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        const state = errorState(problem);
        if (state !== "error") router.replace(`/incidents/status?state=${state}`);
        else setError("분석 정보를 불러오지 못했습니다.");
      });
    return () => controller.abort();
  }, [incident, incidentId, revision, router, supported]);

  async function retry(jobId: number) {
    setRetrying(jobId);
    setError("");
    try {
      await employeeRequest(`employee/jobs/${jobId}/retry`, { method: "POST" });
      setRevision((value) => value + 1);
    } catch {
      setError("재분석 요청을 처리하지 못했습니다.");
    } finally {
      setRetrying(undefined);
    }
  }

  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail="AI 검토" title={analysisScreens[screen].title}>
      <div className={css.smallActions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>
        {screen !== "overview" && <ActionLink href={analysisHref(incidentId)}>AI 자료 분석</ActionLink>}</div>
    </WorkspaceTitle>
    {error && <p role="alert">{error}</p>}
    {supported && result ? <>
      <div className={work.columns}>
        <section className={work.panel}>
          <h2>{screen === "history" ? "분석 버전" : "분석 상태"}</h2>
          {screen === "history" ? result.analysis.versions.map((version) => <InfoCard key={version.analysisVersionId}
            label={`R-${String(version.versionNo).padStart(3, "0")} · ${version.jobType}`} description={version.createdAt.replace("T", " ")} />)
            : result.analysis.jobs.map((job) => <div className={work.infoCard} key={job.jobId}>
              <div className={css.rowBetween}><strong>{job.jobType} · {jobLabels[job.jobStatus] ?? job.jobStatus}</strong>
                {screen === "reanalysis" && job.jobStatus === "FAILED" && <button className={styles.button} type="button" disabled={retrying !== undefined} onClick={() => void retry(job.jobId)}>다시 요청</button>}
              </div>
              {job.failureReason && <p>{job.failureReason}</p>}
            </div>)}
        </section>
        <section className={work.panel}>
          <h2>{screen === "timeline" || screen === "reanalysis" ? "사건 타임라인" : "증빙 자료"}</h2>
          {screen === "timeline" || screen === "reanalysis" ? <TimelineList events={result.analysis.events} />
            : result.documents.evidenceFiles.map((file) => <InfoCard key={file.evidenceFileId} label={file.documentType ?? "미분류 증빙"}
              description={`증빙 버전 ${file.evidenceVersionId}`} />)}
        </section>
      </div>
      {screen === "overview" && <>
        <section className={work.panel}><h2>사건 요약</h2><SummarySentences summary={result.analysis.summary} /></section>
        <div className={work.columns}>
          <section className={work.panel}><h2>사건 타임라인</h2><TimelineList events={result.analysis.events} /></section>
          <section className={work.panel}><h2>확인 필요 항목</h2><DiscrepancyList items={result.analysis.discrepancies} /></section>
        </div>
      </>}
      <div className={styles.actions}><ActionLink href={analysisHref(incidentId, "reanalysis")}>AI 재분석</ActionLink>
        <ActionLink href={analysisHref(incidentId, "history")}>AI 분석 변경 이력</ActionLink><ActionLink href={analysisHref(incidentId, "timeline")}>사건 타임라인</ActionLink></div>
    </> : supported ? !error && <p role="status">분석 정보를 불러오는 중입니다.</p> :
      <p>현재 사건의 이 화면에 표시할 검토 자료가 없습니다.</p>}
  </main>;
}
