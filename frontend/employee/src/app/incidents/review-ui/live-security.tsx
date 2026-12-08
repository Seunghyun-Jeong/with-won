import type { BankSecurityEvent } from "../../employee-service";
import work from "../workspace.module.css";
import css from "./review.module.css";

const typeLabels: Record<string, string> = { LOGIN: "접속", DEVICE: "기기 정보", WARNING: "위험 경고", RESPONSE: "고객 응답" };
const warningKinds: Record<string, string> = { PHISHING_TRANSFER: "보이스피싱 의심 이체 경고" };
const answerLabels: Record<string, string> = { NORMAL: "그대로 진행", CANCEL: "거래 취소" };

const clock = (occurredAt: string) => occurredAt.slice(11, 16);

function Tag({ children, caution }: { children: string; caution?: boolean }) {
  return <span className={css.tag} data-tone={caution ? "amber" : "neutral"}>{children}</span>;
}

function responseText(response: BankSecurityEvent) {
  const answer = response.eventData?.answer;
  return `고객 응답 ${clock(response.occurredAt)}${answer ? ` · ${answerLabels[answer] ?? answer}` : ""}`;
}

function SecurityItem({ event, responses }: { event: BankSecurityEvent; responses: BankSecurityEvent[] }) {
  const data = event.eventData ?? {};
  const isDevice = event.eventType === "LOGIN" || event.eventType === "DEVICE";
  const proceeded = (event.eventType === "RESPONSE" ? [event] : responses).some((response) => response.eventData?.answer === "NORMAL");
  return <li className={`${work.infoCard} ${css.securityItem}`}>
    <div className={css.securityHead}>
      <strong>{typeLabels[event.eventType] ?? event.eventType}</strong>
      <span className={css.securityMeta}>{event.occurredAt.slice(0, 16).replace("T", " ")}</span>
      {data.newDevice !== undefined && <Tag caution={data.newDevice}>{data.newDevice ? "새 기기" : "등록된 기기"}</Tag>}
      {data.remoteApp !== undefined && <Tag caution={data.remoteApp}>{data.remoteApp ? "원격 제어 앱 감지" : "원격 앱 없음"}</Tag>}
      {proceeded && <Tag caution>경고 뒤 그대로 진행</Tag>}
    </div>
    {isDevice && (data.ip || data.deviceId) && <p>{[data.ip && `IP ${data.ip}`, data.deviceId && `기기 ${data.deviceId}`].filter(Boolean).join(" · ")}</p>}
    {event.eventType === "WARNING" && <>
      {data.kind && <p>{warningKinds[data.kind] ?? data.kind}</p>}
      {data.message && <p>{data.message}</p>}
    </>}
    {event.eventType === "RESPONSE" && data.answer && <p>{answerLabels[data.answer] ?? data.answer}</p>}
    {responses.map((response) => <p key={response.id}>{responseText(response)}</p>)}
    {event.transactionId !== null && <span className={css.securityMeta}>관련 거래 #{event.transactionId}</span>}
  </li>;
}

// 고객 응답은 warningEventId로 짝 경고 항목에 붙이고, 짝을 못 찾은 응답만 따로 한 항목으로 둔다.
export function LiveSecurity({ events }: { events: BankSecurityEvent[] }) {
  const warningIds = new Set(events.filter(({ eventType }) => eventType === "WARNING").map(({ id }) => id));
  const attached = (event: BankSecurityEvent) => event.eventType === "RESPONSE"
    && event.eventData?.warningEventId !== undefined && warningIds.has(event.eventData.warningEventId);
  const items = events.filter((event) => !attached(event));
  return <section className={work.panel}>
    <h2>은행 보안 기록</h2>
    {items.length === 0 ? <p role="status">이 사건 고객의 은행 보안 기록이 없습니다.</p>
      : <ul className={css.securityList}>{items.map((event) => <SecurityItem key={event.id} event={event}
        responses={event.eventType === "WARNING" ? events.filter((other) => attached(other) && other.eventData?.warningEventId === event.id) : []} />)}</ul>}
  </section>;
}
