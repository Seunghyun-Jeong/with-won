import type { IncidentAnalysis } from "../../employee-service";
import { InfoCard } from "../workspace";
import { CheckedText } from "./checked-text";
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
    <span><CheckedText text={event.description} check={event.evidenceData} incidentId={incidentId} /></span>
  </li>)}</ul>;
}

export function DiscrepancyList({ items }: { items: IncidentAnalysis["discrepancies"] }) {
  if (!items.length) return <p>확인 필요 항목이 없습니다.</p>;
  return <>{items.map((item) => <InfoCard key={item.discrepancyId} label={item.aiValue}
    description={reviewLabels[item.reviewStatus] ?? item.reviewStatus} />)}</>;
}
