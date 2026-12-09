"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { analysisHref } from "../../../analysis-routes";
import { errorState, getAiJob, jobTypeLabel } from "../../../employee-service";
import { FraudTypeLine } from "../../review-ui/analysis-findings";
import { CheckedText } from "../../review-ui/checked-text";
import { jobLabels } from "../../review-ui/live-analysis";
import { caseSectionHref, type CaseSection } from "./case-sections";
import { ReanalysisDialog } from "./reanalysis-dialog";
import { TimelineSection } from "./timeline-section";
import { AiBadge, Message, PageTitle, shortWon, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";
import styles from "./analysis-section.module.css";

type CheckLine = { text: string; to: CaseSection; toLabel: string };

const pollMs = 3000;

// 팝업에서 요청한 재분석 작업들(타임라인, 사건 요약)이 모두 끝날 때까지 상태를 확인하고, 끝나면 분석 결과를 다시 읽는다.
// jobKey는 작업 id를 쉼표로 이은 값이다. 배열을 그대로 의존성에 넣으면 렌더마다 새 배열이라 조회가 다시 시작된다.
function useWatchedJobs(jobKey: string, onFinished: () => void) {
  const router = useRouter();
  const [status, setStatus] = useState<{ jobKey: string; text: string; error: boolean }>();

  useEffect(() => {
    if (!jobKey) return;
    const ids = jobKey.split(",").map(Number);
    const controller = new AbortController();
    let timer: ReturnType<typeof setTimeout>;
    const poll = () => {
      Promise.all(ids.map((id) => getAiJob(id, controller.signal))).then((jobs) => {
        const text = jobs.map((job) => `${jobTypeLabel(job.jobType)} ${jobLabels[job.jobStatus] ?? job.jobStatus}`
          + (job.jobStatus === "FAILED" && job.failureReason ? ` · ${job.failureReason}` : "")).join(" / ");
        setStatus({ jobKey, error: jobs.some((job) => job.jobStatus === "FAILED"), text: `AI 재분석 ${text}` });
        if (jobs.some((job) => job.jobStatus === "QUEUED" || job.jobStatus === "RUNNING")) timer = setTimeout(poll, pollMs);
        else onFinished();
      }).catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        if (errorState(problem) === "session") router.replace("/incidents/status?state=session");
        else setStatus({ jobKey, text: "재분석 진행 상태를 확인하지 못했습니다. 화면을 새로 열어 주세요.", error: true });
      });
    };
    poll();
    return () => { controller.abort(); clearTimeout(timer); };
    // onFinished는 렌더마다 새로 만들어진다. 같은 작업을 다시 조회하지 않게 jobKey만 기준으로 한다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [jobKey, router]);

  // 이전 요청의 상태 문구가 새 요청에 잠깐 보이지 않게 지금 지켜보는 작업들 것만 돌려준다.
  return status?.jobKey === jobKey ? status : undefined;
}

export function AnalysisSection({ data }: { data: CaseData }) {
  const { incidentId, summary, analysis, documents, analysisError } = data;
  const [reanalysisOpen, setReanalysisOpen] = useState(false);
  const [watchedJobs, setWatchedJobs] = useState("");
  const jobStatus = useWatchedJobs(watchedJobs, data.reload);
  const pendingChanges = analysis?.changes.length ?? 0;
  const damage = summary.damageSummary;
  const sentences = analysis?.summary?.data.sentences ?? [];
  // 요약의 checks는 진술끼리 맞지 않는 점만 담는다(summary-v2). 근거가 확인된 것만 이 칸에, 나머지는 직원 확인 필요로 간다.
  const verified = (analysis?.summary?.data.checks ?? []).filter((check) => check.status === "VERIFIED");
  const needs: CheckLine[] = analysis ? [
    ...[...sentences, ...(analysis.summary?.data.checks ?? [])]
      .filter((finding) => finding.status && finding.status !== "VERIFIED")
      .map((finding) => ({ text: finding.displayText, to: "evidence" as const, toLabel: "증빙자료 검토" })),
    ...analysis.discrepancies.filter((item) => item.reviewStatus === "OPEN")
      .map((item) => ({ text: item.aiValue, to: "evidence" as const, toLabel: "증빙자료 검토" })),
    ...analysis.events.filter((event) => !event.excluded && event.evidenceData?.status && event.evidenceData.status !== "VERIFIED")
      .map((event) => ({ text: event.description, to: "timeline" as const, toLabel: "사건 타임라인" })),
    ...analysis.jobs.filter((job) => job.jobStatus === "FAILED")
      .map((job) => ({ text: `${jobTypeLabel(job.jobType)} 실패${job.failureReason ? `: ${job.failureReason}` : ""}`, to: "evidence" as const, toLabel: "증빙자료 검토" })),
  ] : [];

  return <div className={styles.page}>
    <PageTitle title="AI 사건 분석 종합" description="사건의 핵심 내용과 확인할 근거를 한눈에 살펴보세요."
      action={summary.permissions.canEdit && <div className={css.actions}>
        {/* 재분석 결과는 바로 반영되지 않고 변경안으로 쌓인다. 검토할 변경안이 있을 때만 이동 버튼을 보인다. */}
        {pendingChanges > 0 && <Link href={analysisHref(incidentId, "approval")} className={css.outline}>변경안 검토 ({pendingChanges})</Link>}
        <button type="button" className={css.primary} onClick={() => setReanalysisOpen(true)}>AI 재분석</button>
      </div>} />
    {jobStatus && <Message message={jobStatus} />}

    <section className={styles.metrics} aria-label="사건 규모">
      <div><span>신고 피해액</span><strong>{damage ? shortWon(damage.claimedAmount) : "—"}</strong></div>
      <div><span>피해 거래 후보</span><strong>{damage ? `${damage.claimedCount}건` : "—"}</strong></div>
      <div><span>제출 증빙</span><strong>{documents ? `${documents.evidenceFiles.length}개` : "—"}</strong></div>
    </section>

    <div className={styles.reviewGrid}>
      <section className={`${styles.panel} ${styles.priority}`} aria-labelledby="analysis-needs-title">
        <header className={styles.panelHead}>
          <div><span className={styles.eyebrow}>우선 확인</span><h2 id="analysis-needs-title">직원 확인 필요</h2></div>
          {needs.length > 0 && <span className={styles.count}>{needs.length}건</span>}
        </header>
        {needs.length === 0 ? <p className={styles.empty}>지금 확인이 필요한 항목이 없습니다.</p>
          : <ol className={styles.reviewList}>{needs.map((line, index) => <li key={index}>
            <span className={styles.itemNumber}>{String(index + 1).padStart(2, "0")}</span>
            <div><p>{line.text}</p><Link href={caseSectionHref(incidentId, line.to)}>{line.toLabel}로 이동 <span aria-hidden="true">↗</span></Link></div>
          </li>)}</ol>}
      </section>
      <section className={styles.panel} aria-labelledby="analysis-verified-title">
        <header className={styles.panelHead}>
          <div><span className={styles.eyebrow}>근거 확인 완료</span><h2 id="analysis-verified-title">진술 불일치</h2></div>
          {verified.length > 0 && <span className={styles.count} data-tone="green">{verified.length}건</span>}
        </header>
        {verified.length === 0 ? <p className={styles.empty}>근거로 확인된 진술 불일치가 없습니다.</p>
          : <ul className={styles.verifiedList}>{verified.map((check, index) => <li key={index}>
            <CheckedText text={check.displayText} check={check} incidentId={incidentId} />
          </li>)}</ul>}
      </section>
    </div>

    <section className={`${styles.panel} ${styles.summaryPanel}`} aria-labelledby="analysis-summary-title">
      <header className={styles.panelHead}>
        <div><span className={styles.eyebrow}>사건 맥락</span><h2 id="analysis-summary-title"><AiBadge heading />핵심 요약</h2></div>
      </header>
      {analysis && <FraudTypeLine fraudType={analysis.fraudType} incidentId={incidentId} />}
      {analysisError ? <p role="alert">{analysisError}</p>
        : !analysis ? <p role="status">AI 분석 결과를 불러오는 중입니다.</p>
          : sentences.length === 0 ? <p className={styles.empty}>등록된 사건 요약이 없습니다.</p>
            : <ol className={styles.summaryList}>{sentences.map((sentence, index) => <li key={index}>
              <span className={styles.summaryNumber}>{String(index + 1).padStart(2, "0")}</span>
              <p><CheckedText text={sentence.displayText} check={sentence} incidentId={incidentId} /></p>
            </li>)}</ol>}
      <p className={styles.summaryNote}>AI 분석은 심사 참고자료입니다. 근거 표시를 선택하면 원문을 볼 수 있습니다.</p>
    </section>

    <TimelineSection data={data} />

    {reanalysisOpen && <ReanalysisDialog data={data} onClose={() => setReanalysisOpen(false)} onRequested={(jobIds) => {
      setReanalysisOpen(false);
      setWatchedJobs(jobIds.join(","));
      data.reload();
    }} />}
  </div>;
}
