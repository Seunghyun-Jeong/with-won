"use client";

import { useState } from "react";
import { saveReviewAction, type BankSecurityEvent, type IncidentAnalysis, type ReviewActionBody } from "../../../employee-service";
import { CheckDetails } from "../../review-ui/checked-text";
import { TimelineForm, type SaveBody } from "../../review-ui/live-review-actions";
import { Badge, Message, PageTitle, useMutation, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";

type AiEvent = IncidentAnalysis["events"][number];
type Item =
  | { kind: "event"; key: string; at: string | null; precision: string | null; title: string; source: string; event: AiEvent }
  | { kind: "bank"; key: string; at: string; precision: "MINUTE"; title: string; source: string; event: BankSecurityEvent };

const bankTypeLabels: Record<string, string> = { LOGIN: "접속 기록", DEVICE: "기기 정보", WARNING: "위험 경고 안내", RESPONSE: "경고에 대한 고객 응답" };
const answerLabels: Record<string, string> = { NORMAL: "그대로 진행", CANCEL: "거래 취소" };
type Mode = { kind: "add" } | { kind: "update"; event: AiEvent } | { kind: "exclude"; event: AiEvent };

function itemsOf(analysis: IncidentAnalysis): Item[] {
  const events: Item[] = analysis.events.filter((event) => !event.excluded).map((event) => ({
    kind: "event", key: `e${event.id}`, at: event.occurredAt, precision: event.timePrecision, title: event.description,
    source: event.sourceType === "EMPLOYEE" ? "담당자 수정" : "AI 추출", event,
  }));
  const bank: Item[] = analysis.bankSecurityEvents.map((event) => ({
    kind: "bank", key: `b${event.id}`, at: event.occurredAt, precision: "MINUTE",
    title: bankTypeLabels[event.eventType] ?? event.eventType, source: "은행 보안 기록", event,
  }));
  // 시각을 모르는 항목은 추정하지 않고 맨 뒤에 둔다(직원-6).
  return [...events, ...bank].sort((a, b) => (a.at ?? "9999").localeCompare(b.at ?? "9999"));
}

const dayOf = (item: Item) => item.at && item.precision !== "UNKNOWN" ? item.at.slice(0, 10).replaceAll("-", ".") : "시각 불명";
const timeOf = (item: Item) => item.at && item.precision === "MINUTE" ? item.at.slice(11, 16) : item.precision === "DAY" ? "시각 미상" : "—";

function BankDetail({ event }: { event: BankSecurityEvent }) {
  const data = event.eventData ?? {};
  const lines = [
    data.ip && `IP ${data.ip}`, data.deviceId && `기기 ${data.deviceId}`,
    data.newDevice !== undefined && (data.newDevice ? "새 기기에서 접속" : "등록된 기기"),
    data.remoteApp !== undefined && (data.remoteApp ? "원격 제어 앱 감지" : "원격 제어 앱 없음"),
    data.message, data.answer && `고객 응답: ${answerLabels[data.answer] ?? data.answer}`,
    event.transactionId !== null && `관련 거래 #${event.transactionId}`,
  ].filter(Boolean) as string[];
  return <>
    {lines.length ? <div className={css.infoBox}>{lines.map((line) => <p key={line}>{line}</p>)}</div> : <p className={css.note}>추가 정보가 없습니다.</p>}
    <p className={css.note}>모의 은행 보안 기록입니다. 고객 화면에는 보이지 않습니다.</p>
  </>;
}

export function TimelineSection({ data }: { data: CaseData }) {
  const { incidentId, summary, analysis, analysisError } = data;
  const canEdit = summary.permissions.canEdit;
  const items = analysis ? itemsOf(analysis) : [];
  const [selectedKey, setSelectedKey] = useState<string>();
  const [mode, setMode] = useState<Mode>();
  const { busy, message, run } = useMutation(data.reload);
  const selected = items.find((item) => item.key === selectedKey) ?? items[0];

  async function submit(body: SaveBody) {
    if (body.reviewType !== "TIMELINE") return;
    const done = { ADD: "타임라인 항목을 추가했습니다.", UPDATE: "타임라인 항목을 수정했습니다.", EXCLUDE: "타임라인 항목을 제외했습니다." }[body.action];
    const saved = await run(() => saveReviewAction(incidentId, { ...body, version: summary.version } as ReviewActionBody), done);
    if (saved) {
      setMode(undefined);
      data.reload();
    }
  }

  const aiCount = analysis?.events.filter((event) => !event.excluded).length ?? 0;

  return <>
    <PageTitle title="AI 사건 타임라인" core description="서로 다른 자료에 흩어진 사건의 흐름을 시간순으로 재구성합니다." />
    <Message message={message} />
    <section className={css.card}>
      <div className={css.cardHead}>
        <div>
          <h2>사건 타임라인</h2>
          <p>{summary.analysisSummary ? `AI 분석 v${summary.analysisSummary.versionNo} · ` : ""}{aiCount}개 사건 이벤트 · 은행 기록 {analysis?.bankSecurityEvents.length ?? 0}건</p>
        </div>
        {canEdit && <button type="button" className={`${css.secondary} ${css.small}`} disabled={busy} onClick={() => setMode({ kind: "add" })}>이벤트 추가 +</button>}
      </div>
      {analysisError ? <p role="alert">{analysisError}</p> : !analysis ? <p role="status">타임라인을 불러오는 중입니다.</p>
        : <div className={css.timelineGrid}>
          <div>
            {items.length === 0 ? <p className={css.note}>표시할 타임라인이 없습니다.</p> : <ol className={css.timelineList}>
              {items.map((item, index) => {
                const day = dayOf(item);
                const header = index === 0 || dayOf(items[index - 1]) !== day ? day : undefined;
                return <li key={item.key}>
                  {header && <p className={css.note}>{header}</p>}
                  <button type="button" aria-pressed={item.key === selected?.key} onClick={() => { setSelectedKey(item.key); setMode(undefined); }}>
                    <span className={css.num}>{index + 1}</span>
                    <span>
                      <time>{timeOf(item)}</time>
                      <strong>{item.title}</strong>
                      <em data-source={item.kind === "bank" ? "bank" : item.source === "담당자 수정" ? "employee" : undefined}>{item.source}</em>
                    </span>
                  </button>
                </li>;
              })}
            </ol>}
          </div>
          <aside className={css.detailPanel}>
            {mode?.kind === "add" ? <>
              <h3>이벤트 추가</h3>
              <TimelineForm mode={mode} busy={busy} onSubmit={(body) => void submit(body)} onCancel={() => setMode(undefined)} />
            </> : !selected ? <p className={css.note}>왼쪽에서 이벤트를 고르면 근거를 볼 수 있습니다.</p> : <>
              <h3>근거 상세</h3>
              <p className={css.note}>선택 이벤트 · {selected.title}</p>
              {selected.kind === "bank" ? <BankDetail event={selected.event} /> : <>
                {selected.event.evidenceData ? <CheckDetails check={selected.event.evidenceData} incidentId={incidentId} />
                  : <p className={css.note}>연결된 근거가 없습니다.</p>}
                <div>{selected.event.evidenceData?.status === "VERIFIED" ? <Badge tone="green">근거 확인 가능</Badge>
                  : selected.event.evidenceData?.status ? <Badge tone="amber">근거 확인 필요</Badge> : <Badge tone="gray">담당자 입력</Badge>}</div>
                {mode && mode.event.id === selected.event.id
                  ? <TimelineForm key={`${mode.kind}-${mode.event.id}`} mode={mode} busy={busy} onSubmit={(body) => void submit(body)} onCancel={() => setMode(undefined)} />
                  : canEdit && <div className={css.actions} style={{ justifyContent: "center" }}>
                    <button type="button" className={`${css.secondary} ${css.small}`} disabled={busy} onClick={() => setMode({ kind: "update", event: selected.event })}>수정</button>
                    <button type="button" className={`${css.secondary} ${css.small}`} disabled={busy} onClick={() => setMode({ kind: "exclude", event: selected.event })}>제외</button>
                  </div>}
              </>}
            </>}
          </aside>
        </div>}
    </section>
    <p className={css.note}>AI가 추출한 고객 진술과 은행의 접속 기록, 경고 안내, 고객 응답을 한 타임라인에 배치합니다. 수정·제외해도 AI 원본은 이력으로 남습니다.</p>
  </>;
}
