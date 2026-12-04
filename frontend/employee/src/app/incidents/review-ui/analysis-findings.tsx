import { Pill } from "../../incident-list";
import type { IncidentAnalysis } from "../../employee-service";
import { InfoCard } from "../workspace";
import css from "./review.module.css";

type Events = IncidentAnalysis["events"];

export const reviewLabels: Record<string, string> = { OPEN: "확인 전", RESOLVED: "확인 완료" };

// 근거가 확인된 항목은 대부분이라 표시하지 않고, 확인이 필요한 항목에만 표시를 붙인다.
export function NeedsCheck({ status }: { status?: string }) {
  return status && status !== "VERIFIED" ? <Pill value="근거 확인 필요" /> : null;
}

export function formatTime({ occurredAt, timePrecision }: Events[number]) {
  if (!occurredAt || (timePrecision !== "MINUTE" && timePrecision !== "DAY")) return "시각 불명";
  const [date, time = ""] = occurredAt.split("T");
  const day = date.replaceAll("-", ".");
  return timePrecision === "DAY" ? day : `${day} ${time.slice(0, 5)}`;
}

export function SummarySentences({ summary }: { summary: IncidentAnalysis["summary"] }) {
  const sentences = summary?.data.sentences ?? [];
  if (!sentences.length) return <p>등록된 사건 요약이 없습니다.</p>;
  return <div className={css.findings}>{sentences.map((sentence, index) =>
    <p key={index}>{sentence.displayText} <NeedsCheck status={sentence.status} /></p>)}</div>;
}

export function TimelineList({ events }: { events: Events }) {
  const shown = events.filter((event) => !event.excluded);
  if (!shown.length) return <p>표시할 타임라인이 없습니다.</p>;
  return <ul className={css.timeline}>{shown.map((event) => <li key={event.id}>
    <time>{formatTime(event)}</time>
    <span>{event.description} <NeedsCheck status={event.evidenceData?.status} /></span>
  </li>)}</ul>;
}

export function DiscrepancyList({ items }: { items: IncidentAnalysis["discrepancies"] }) {
  if (!items.length) return <p>확인 필요 항목이 없습니다.</p>;
  return <>{items.map((item) => <InfoCard key={item.discrepancyId} label={item.aiValue}
    description={reviewLabels[item.reviewStatus] ?? item.reviewStatus} />)}</>;
}
