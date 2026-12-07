"use client";

import Link from "next/link";
import { analysisHref } from "../../../analysis-routes";
import { jobTypeLabel } from "../../../employee-service";
import { SummarySentences } from "../../review-ui/analysis-findings";
import { caseSectionHref, type CaseSection } from "./case-sections";
import { PageTitle, shortWon, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";

export const reviewStatusLabels: Record<string, string> = { PENDING: "직원 검토 전", APPROVED: "직원 승인", DISMISSED: "직원 무시" };

type CheckLine = { text: string; to?: CaseSection; toLabel?: string };

export function AnalysisSection({ data }: { data: CaseData }) {
  const { incidentId, summary, analysis, documents, analysisError } = data;
  const damage = summary.damageSummary;
  const version = summary.analysisSummary;

  const verified = (analysis?.summary?.data.checks ?? []).filter((check) => check.status === "VERIFIED");
  const needs: CheckLine[] = analysis ? [
    ...[...(analysis.summary?.data.sentences ?? []), ...(analysis.summary?.data.checks ?? [])]
      .filter((finding) => finding.status && finding.status !== "VERIFIED")
      .map((finding) => ({ text: `근거 확인 필요: ${finding.displayText}`, to: "evidence" as const, toLabel: "증빙자료 검토" })),
    ...analysis.discrepancies.filter((item) => item.reviewStatus === "OPEN")
      .map((item) => ({ text: item.aiValue, to: "evidence" as const, toLabel: "증빙자료 검토" })),
    ...analysis.events.filter((event) => !event.excluded && event.evidenceData?.status && event.evidenceData.status !== "VERIFIED")
      .map((event) => ({ text: `타임라인 근거 확인: ${event.description}`, to: "timeline" as const, toLabel: "사건 타임라인" })),
    ...analysis.jobs.filter((job) => job.jobStatus === "FAILED")
      .map((job) => ({ text: `${jobTypeLabel(job.jobType)} 실패${job.failureReason ? `: ${job.failureReason}` : ""}`, to: "evidence" as const, toLabel: "증빙자료 검토" })),
  ] : [];

  return <>
    <PageTitle title="AI 사건 분석 종합" core description="수많은 증빙자료를 직접 읽기 전에 사건 전체를 빠르게 이해합니다."
      action={<Link href="/" className={`${css.secondary} ${css.small}`}>‹ 사건 목록</Link>} />
    <div className={css.statGrid}>
      <div className={css.stat}><p>신고 피해액</p><strong>{damage ? shortWon(damage.claimedAmount) : "—"}</strong></div>
      <div className={css.stat}><p>피해 거래 후보</p><strong>{damage ? `${damage.claimedCount}건` : "—"}</strong></div>
      <div className={css.stat}><p>제출 증빙</p><strong>{documents ? `${documents.evidenceFiles.length}개` : "—"}</strong></div>
    </div>
    <section className={css.aiCard}>
      <div className={css.aiHead}><h2>✦ AI 핵심 요약</h2>{version && <span>분석 v{version.versionNo}</span>}</div>
      {analysisError ? <p role="alert">{analysisError}</p>
        : !analysis ? <p role="status">AI 분석 결과를 불러오는 중입니다.</p>
          : <SummarySentences summary={analysis.summary} incidentId={incidentId} />}
      <p>AI 분석 결과는 심사 참고자료이며 직원 확정 전입니다. 밑줄 친 문장에 마우스를 올리면 근거 원문을 볼 수 있습니다.</p>
    </section>
    <div className={css.twoCol}>
      <section className={css.card}>
        <h2 className={css.sectionTitle}>주요 발견 사항</h2>
        {verified.length === 0 ? <p className={css.note}>근거가 확인된 발견 사항이 아직 없습니다.</p>
          : <ul className={css.checkList}>{verified.map((check, index) => <li key={index} data-kind="ok">{check.displayText}</li>)}</ul>}
      </section>
      <section className={css.card}>
        <h2 className={css.sectionTitle}>직원 확인 필요</h2>
        {needs.length === 0 ? <p className={css.note}>지금 확인이 필요한 항목이 없습니다.</p>
          : <ul className={css.checkList}>{needs.map((line, index) => <li key={index} data-kind="warn">
            <span>{line.text}</span>
            {line.to && <Link href={caseSectionHref(incidentId, line.to)}>→ {line.toLabel}</Link>}
          </li>)}</ul>}
      </section>
    </div>
    <div className={css.footerBar}>
      <span>{version ? `AI 분석 버전 ${version.versionNo} · ${reviewStatusLabels[version.reviewStatus] ?? version.reviewStatus}` : "AI 분석 결과 없음"}</span>
      {summary.permissions.canEdit && <div className={css.actions}>
        <Link href={analysisHref(incidentId, "reanalysis")} className={css.secondary}>AI 재분석</Link>
        <Link href={analysisHref(incidentId, "approval")} className={css.primary}>
          변경안 검토{analysis && analysis.changes.length > 0 ? ` (${analysis.changes.length})` : ""}</Link>
      </div>}
    </div>
  </>;
}
