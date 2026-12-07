import type { IncidentAnalysis } from "../../employee-service";
import { InfoCard } from "../workspace";
import { CheckDetails, CheckedText } from "./checked-text";
import { TimelineText } from "./timeline-evidence";
import css from "./review.module.css";

type Events = IncidentAnalysis["events"];

export const reviewLabels: Record<string, string> = { OPEN: "확인 전", RESOLVED: "확인 완료" };

export function formatTime({ occurredAt, timePrecision }: Events[number]) {
  if (!occurredAt || (timePrecision !== "MINUTE" && timePrecision !== "DAY")) return "시각 불명";
  const [date, time = ""] = occurredAt.split("T");
  const day = date.replaceAll("-", ".");
  return timePrecision === "DAY" ? day : `${day} ${time.slice(0, 5)}`;
}

export function SummarySentences({ summary, incidentId }: { summary: IncidentAnalysis["summary"]; incidentId?: string }) {
  const sentences = summary?.data.sentences ?? [];
  if (!sentences.length) return <p>등록된 사건 요약이 없습니다.</p>;
  return <div className={css.findings}>{sentences.map((sentence, index) =>
    <p key={index}><CheckedText text={sentence.displayText} check={sentence} incidentId={incidentId} /></p>)}</div>;
}

export function TimelineList({ events, incidentId }: { events: Events; incidentId?: string }) {
  const shown = events.filter((event) => !event.excluded);
  if (!shown.length) return <p>표시할 타임라인이 없습니다.</p>;
  return <ul className={css.timeline}>{shown.map((event) => <li key={event.id}>
    <time>{formatTime(event)}</time>
    <span><TimelineText time={formatTime(event)} text={event.description} check={event.evidenceData} incidentId={incidentId} /></span>
  </li>)}</ul>;
}

export function DiscrepancyList({ items }: { items: IncidentAnalysis["discrepancies"] }) {
  if (!items.length) return <p>확인 필요 항목이 없습니다.</p>;
  return <>{items.map((item) => <InfoCard key={item.discrepancyId} label={item.aiValue}
    description={reviewLabels[item.reviewStatus] ?? item.reviewStatus} />)}</>;
}

// 요약 문장과 타임라인 중 근거 확인이 필요한 항목만 이유와 원본 줄까지 펼쳐 보인다.
// status가 없는 항목(담당자가 고친 행)은 근거 검증 대상이 아니라 넣지 않는다.
// jobType을 주면 그 종류(SUMMARY는 요약, TIMELINE은 타임라인)만 보인다. 변경안 내용을 읽어도 다른 종류는 지금 반영된 값이 같이 오기 때문이다.
export function NeedsCheckFindings({ analysis, incidentId, jobType }: { analysis: IncidentAnalysis; incidentId: string; jobType?: string }) {
  const sentences = jobType && jobType !== "SUMMARY" ? [] : (analysis.summary?.data.sentences ?? []).filter(({ status }) => status && status !== "VERIFIED");
  const events = jobType && jobType !== "TIMELINE" ? [] : analysis.events.filter((event) => !event.excluded && event.evidenceData?.status && event.evidenceData.status !== "VERIFIED");
  if (!sentences.length && !events.length) return <p>확인이 필요한 근거가 없습니다.</p>;
  return <div className={css.needsCheckList}>
    {sentences.map((sentence, index) => <div className={css.needsCheckItem} key={`s${index}`}>
      <p>{sentence.displayText}</p>
      <div className={css.needsCheckDetails}><CheckDetails check={sentence} incidentId={incidentId} /></div>
    </div>)}
    {events.map((event) => <div className={css.needsCheckItem} key={`e${event.id}`}>
      <p><time className={css.needsCheckTime}>{formatTime(event)}</time> {event.description}</p>
      <div className={css.needsCheckDetails}>{event.evidenceData && <CheckDetails check={event.evidenceData} incidentId={incidentId} />}</div>
    </div>)}
  </div>;
}
