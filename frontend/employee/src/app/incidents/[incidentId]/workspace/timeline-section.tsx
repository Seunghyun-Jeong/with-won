"use client";

import { useState } from "react";
import { saveReviewAction, type IncidentAnalysis, type ReviewActionBody } from "../../../employee-service";
import { CheckDetails } from "../../review-ui/checked-text";
import { TimelineForm, type SaveBody } from "../../review-ui/live-review-actions";
import { Badge, Message, useMutation, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";

type AiEvent = IncidentAnalysis["events"][number];
type Item = { key: string; at: string | null; precision: string | null; title: string; source: string; event: AiEvent };
type Mode = { kind: "add" } | { kind: "update"; event: AiEvent } | { kind: "exclude"; event: AiEvent };

function itemsOf(analysis: IncidentAnalysis): Item[] {
  return analysis.events.filter((event) => !event.excluded).map((event) => ({
    key: `e${event.id}`, at: event.occurredAt, precision: event.timePrecision, title: event.description,
    source: event.sourceType === "EMPLOYEE" ? "담당자 수정" : "AI 추출", event,
  })).sort((a, b) => sortKey(a).localeCompare(sortKey(b)));
}

// 날짜가 있는 항목을 시간순으로 먼저 두고, 날짜 불명(TIME)은 시각순으로, 시각 불명(UNKNOWN)은 맨 뒤에 둔다.
// TIME의 날짜 자리는 저장용 고정값(1970-01-01)이라 그대로 정렬하면 맨 앞으로 와 버린다.
const sortKey = (item: Item) => !item.at || item.precision === "UNKNOWN" ? "9999-99"
  : item.precision === "TIME" ? `9999-00T${item.at.slice(11, 16)}` : item.at;
const dayOf = (item: Item) => !item.at || item.precision === "UNKNOWN" ? "시각 불명"
  : item.precision === "TIME" ? "날짜 불명" : item.at.slice(0, 10).replaceAll("-", ".");
const timeOf = (item: Item) => item.at && (item.precision === "MINUTE" || item.precision === "TIME") ? item.at.slice(11, 16)
  : item.precision === "DAY" ? "시각 미상" : "—";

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

  return <section id="analysis-timeline" className={css.card} aria-labelledby="analysis-timeline-title">
    <Message message={message} />
      <div className={css.cardHead}>
        <div>
          <h2 id="analysis-timeline-title">사건 타임라인</h2>
          {analysis && <p>저장된 사건 이벤트 {items.length}건</p>}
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
                      <time dateTime={item.at ?? undefined}>{timeOf(item)}</time>
                      <strong>{item.title}</strong>
                      <em data-source={item.source === "담당자 수정" ? "employee" : undefined}>{item.source}</em>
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
          </aside>
        </div>}
  </section>;
}
