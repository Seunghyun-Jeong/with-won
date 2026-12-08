import type { IncidentAnalysis } from "../../employee-service";
import { InfoCard } from "../workspace";
import { CheckDetails, CheckedText } from "./checked-text";
import { TimelineText } from "./timeline-evidence";
import css from "./review.module.css";

type Events = IncidentAnalysis["events"];

export const reviewLabels: Record<string, string> = { OPEN: "확인 전", RESOLVED: "확인 완료" };

export function formatTime({ occurredAt, timePrecision }: Events[number]) {
  if (!occurredAt || (timePrecision !== "MINUTE" && timePrecision !== "DAY" && timePrecision !== "TIME")) return "시각 불명";
  const [date, time = ""] = occurredAt.split("T");
  // TIME은 날짜 자리가 저장용 고정값이라 시각만 보여 준다.
  if (timePrecision === "TIME") return `날짜 불명 ${time.slice(0, 5)}`;
  const day = date.replaceAll("-", ".");
  return timePrecision === "DAY" ? day : `${day} ${time.slice(0, 5)}`;
}

export function SummarySentences({ summary }: { summary: IncidentAnalysis["summary"] }) {
  const sentences = summary?.data.sentences ?? [];
  if (!sentences.length) return <p>등록된 사건 요약이 없습니다.</p>;
  // 요약 문장은 근거 모달이 없어 상태 배지를 붙이지 않는다(12-07 결정). 확인이 필요한 문장은 NeedsCheckFindings가 이유와 원본 줄까지 보인다.
  return <div className={css.findings}>{sentences.map((sentence, index) => <p key={index}>{sentence.displayText}</p>)}</div>;
}

// 첫 줄은 "사건 분류: 기관 사칭 · 악성 앱, 링크 클릭"이다. 수법은 AI가 정하고 수단은 태깅 결과를 코드가 바꾼 것이다.
// 근거 검증은 수법의 이유 문장을 검사한 결과라서 배지는 그 아래 이유 문장에 붙인다(요약 문장과 같은 모양).
export function FraudTypeLine({ fraudType, incidentId }: { fraudType: IncidentAnalysis["fraudType"]; incidentId?: string }) {
  if (!fraudType) return null;
  const methods = fraudType.methods.map(({ label }) => label).join(", ");
  return <div className={css.fraudType}>
    <strong>사건 분류: {fraudType.label}{methods ? ` · ${methods}` : ""}</strong>
    <p><CheckedText text={fraudType.finding.displayText} check={fraudType.finding} incidentId={incidentId} /></p>
  </div>;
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
