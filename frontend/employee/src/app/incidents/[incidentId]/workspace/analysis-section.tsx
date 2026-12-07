"use client";

import Link from "next/link";
import { analysisHref } from "../../../analysis-routes";
import { jobTypeLabel } from "../../../employee-service";
import { CheckedText } from "../../review-ui/checked-text";
import { caseSectionHref, type CaseSection } from "./case-sections";
import { TimelineSection } from "./timeline-section";
import { PageTitle, shortWon, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";
import styles from "./analysis-section.module.css";

export const reviewStatusLabels: Record<string, string> = { PENDING: "직원 검토 전", APPROVED: "직원 승인", DISMISSED: "직원 무시" };

type CheckLine = { text: string; to: CaseSection; toLabel: string };

export function AnalysisSection({ data }: { data: CaseData }) {
  const { incidentId, summary, analysis, documents, analysisError } = data;
  const damage = summary.damageSummary;
  const version = summary.analysisSummary;
  const sentences = analysis?.summary?.data.sentences ?? [];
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
    <PageTitle title="AI 사건 분석 종합" description="사건의 핵심 내용과 확인할 근거를 한눈에 살펴보세요." />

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
          <div><span className={styles.eyebrow}>근거 확인 완료</span><h2 id="analysis-verified-title">주요 발견 사항</h2></div>
          {verified.length > 0 && <span className={styles.count} data-tone="green">{verified.length}건</span>}
        </header>
        {verified.length === 0 ? <p className={styles.empty}>근거가 확인된 발견 사항이 아직 없습니다.</p>
          : <ul className={styles.verifiedList}>{verified.map((check, index) => <li key={index}>{check.displayText}</li>)}</ul>}
      </section>
    </div>

    <section className={`${styles.panel} ${styles.summaryPanel}`} aria-labelledby="analysis-summary-title">
      <header className={styles.panelHead}>
        <div><span className={styles.eyebrow}>사건 맥락</span><h2 id="analysis-summary-title">AI 핵심 요약</h2></div>
        {version && <span className={styles.version}>분석 v{version.versionNo}</span>}
      </header>
      {analysisError ? <p role="alert">{analysisError}</p>
        : !analysis ? <p role="status">AI 분석 결과를 불러오는 중입니다.</p>
          : sentences.length === 0 ? <p className={styles.empty}>등록된 사건 요약이 없습니다.</p>
            : <ol className={styles.summaryList}>{sentences.map((sentence, index) => <li key={index}>
              <span className={styles.summaryNumber}>{String(index + 1).padStart(2, "0")}</span>
              <p><CheckedText text={sentence.displayText} check={sentence} incidentId={incidentId} /></p>
            </li>)}</ol>}
      <p className={styles.summaryNote}>AI 분석은 심사 참고자료입니다. 근거 확인 필요 표시를 선택하면 원문을 볼 수 있습니다.</p>
    </section>

    <TimelineSection data={data} />

    <div className={css.footerBar}>
      <span>{version ? `AI 분석 버전 ${version.versionNo} · ${reviewStatusLabels[version.reviewStatus] ?? version.reviewStatus}` : "AI 분석 결과 없음"}</span>
      {summary.permissions.canEdit && <div className={css.actions}>
        <Link href={analysisHref(incidentId, "reanalysis")} className={css.secondary}>AI 재분석</Link>
        <Link href={analysisHref(incidentId, "approval")} className={css.primary}>
          변경안 검토{analysis && analysis.changes.length > 0 ? ` (${analysis.changes.length})` : ""}</Link>
      </div>}
    </div>
  </div>;
}
