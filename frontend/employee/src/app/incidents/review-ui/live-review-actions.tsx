"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { analysisHref } from "../../analysis-routes";
import {
  conflictMessage, documentTypeLabel, documentTypes, EmployeeApiError, errorState, saveReviewAction, type IncidentAnalysis, type ReviewActionBody,
  type TimelineEventInput,
} from "../../employee-service";
import styles from "../../page.module.css";
import form from "../compensation-review-ui/compensation-confirm.module.css";
import { ActionLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { TimelineText } from "./timeline-evidence";
import { formatTime, reviewLabels } from "./analysis-findings";
import { useAnalysisData, useIncidentVersion } from "./live-analysis";
import css from "./review.module.css";

type Events = IncidentAnalysis["events"];
export type SaveBody = ReviewActionBody extends infer B ? B extends unknown ? Omit<B, "version"> : never : never;

// 세 화면이 같이 쓰는 로딩과 저장. 409는 최신 상태를 다시 읽고, 인증 오류는 상태 화면으로 보낸다.
export function useReviewScreen(incidentId: string) {
  const router = useRouter();
  const data = useAnalysisData(incidentId, true);
  const [incident, setIncident] = useIncidentVersion(incidentId, data.revision);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");

  // 저장에 성공하면 true. 호출한 쪽이 폼을 닫는 데 쓴다.
  async function save(body: SaveBody, done: string) {
    if (!incident || busy) return false;
    setBusy(true);
    setMessage("");
    try {
      const { version } = await saveReviewAction(incidentId, { ...body, version: incident.version } as ReviewActionBody);
      setIncident({ ...incident, version });
      setMessage(done);
      data.reload();
      return true;
    } catch (problem) {
      if (problem instanceof EmployeeApiError && problem.status === 409) {
        setMessage(conflictMessage);
        data.reload();
      } else if (problem instanceof EmployeeApiError && problem.status === 400) {
        setMessage("요청 내용을 확인해 주세요.");
      } else if (errorState(problem) !== "error") {
        router.replace(`/incidents/status?state=${errorState(problem)}`);
      } else {
        setMessage("저장하지 못했습니다. 잠시 후 다시 시도해 주세요.");
      }
      return false;
    } finally {
      setBusy(false);
    }
  }

  return { result: data.result, loadError: data.error, incident, busy, message, save };
}

export type ReviewScreen = ReturnType<typeof useReviewScreen>;

function Shell({ incidentId, title, screen, children }: { incidentId: string; title: string; screen: ReviewScreen; children: React.ReactNode }) {
  const { loadError, message, result, incident } = screen;
  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail="AI 검토" title={title}>
      <div className={css.smallActions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>
        <ActionLink href={analysisHref(incidentId)}>AI 자료 분석</ActionLink></div>
    </WorkspaceTitle>
    {(message || loadError) && <p role="status">{message || loadError}</p>}
    {result && incident ? children : !loadError && <p role="status">분석 정보를 불러오는 중입니다.</p>}
  </main>;
}

const precisionLabels = { MINUTE: "분까지", DAY: "날짜만", UNKNOWN: "시각 모름" } as const;
type Precision = keyof typeof precisionLabels;
type TimelineMode = { kind: "add" } | { kind: "update"; event: Events[number] } | { kind: "exclude"; event: Events[number] };

// 시각은 "YYYY-MM-DDTHH:mm"으로 들고 있다가 보낼 때 백엔드의 LocalDateTime 형식으로 맞춘다.
function toEvent(precision: Precision, at: string, description: string): TimelineEventInput {
  if (precision === "UNKNOWN") return { timePrecision: precision, description };
  return { timePrecision: precision, description, occurredAt: precision === "DAY" ? `${at.slice(0, 10)}T00:00:00` : `${at}:00` };
}

export function TimelineForm({ mode, busy, onSubmit, onCancel }: {
  mode: TimelineMode; busy: boolean; onSubmit: (body: SaveBody) => void; onCancel: () => void;
}) {
  const source = mode.kind === "add" ? undefined : mode.event;
  const [precision, setPrecision] = useState<Precision>(source?.timePrecision === "MINUTE" || source?.timePrecision === "DAY" ? source.timePrecision : "UNKNOWN");
  const [at, setAt] = useState(source?.occurredAt?.slice(0, 16) ?? "");
  const [description, setDescription] = useState(source?.description ?? "");
  const [reason, setReason] = useState("");
  const editing = mode.kind !== "exclude";
  const timeReady = precision === "UNKNOWN" || (precision === "DAY" ? at.length >= 10 : at.length === 16);
  const ready = !busy && reason.trim() !== "" && (!editing || (description.trim() !== "" && timeReady));

  function submit() {
    const why = reason.trim();
    if (mode.kind === "exclude") return onSubmit({ reviewType: "TIMELINE", action: "EXCLUDE", payload: { eventId: mode.event.id }, reason: why });
    const event = toEvent(precision, at, description.trim());
    if (mode.kind === "add") return onSubmit({ reviewType: "TIMELINE", action: "ADD", payload: { event }, reason: why });
    onSubmit({ reviewType: "TIMELINE", action: "UPDATE", payload: { eventId: mode.event.id, event }, reason: why });
  }

  return <div className={work.infoCard}>
    <strong>{mode.kind === "add" ? "항목 추가" : mode.kind === "update" ? "항목 수정" : "항목 제외"}</strong>
    {mode.kind === "exclude" && <p>{mode.event.description}</p>}
    {editing && <>
      <label className={form.field}>시각 정밀도 <select value={precision} onChange={(event) => setPrecision(event.target.value as Precision)}>
        {Object.entries(precisionLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>
      {precision === "MINUTE" && <label className={form.field}>일시
        <input type="datetime-local" value={at} onChange={(event) => setAt(event.target.value)} /></label>}
      {precision === "DAY" && <label className={form.field}>날짜
        <input type="date" value={at.slice(0, 10)} onChange={(event) => setAt(`${event.target.value}T${at.slice(11, 16) || "00:00"}`)} /></label>}
      <label className={form.field}>설명
        <textarea rows={3} value={description} onChange={(event) => setDescription(event.target.value)} /></label>
    </>}
    <label className={form.field}>사유
      <textarea rows={2} value={reason} onChange={(event) => setReason(event.target.value)} /></label>
    <div className={styles.actions}>
      <button className={styles.primary} type="button" disabled={!ready} onClick={submit}>저장</button>
      <button className={styles.button} type="button" disabled={busy} onClick={onCancel}>취소</button>
    </div>
  </div>;
}

const timelineDone = { ADD: "항목을 추가했습니다.", UPDATE: "항목을 수정했습니다.", EXCLUDE: "항목을 제외했습니다." } as const;

export function LiveTimelineEdit({ incidentId }: { incidentId: string }) {
  const screen = useReviewScreen(incidentId);
  const [mode, setMode] = useState<TimelineMode>();
  const { result, incident, busy } = screen;
  const shown = result?.analysis.events.filter((event) => !event.excluded) ?? [];

  async function submit(body: SaveBody) {
    if (body.reviewType !== "TIMELINE") return;
    if (await screen.save(body, timelineDone[body.action])) setMode(undefined);
  }

  return <Shell incidentId={incidentId} title="사건 타임라인 편집" screen={screen}>
    <section className={work.panel}>
      <h2>현재 사건 타임라인</h2>
      {incident && !incident.canEdit && <p>담당 직원만 고칠 수 있습니다.</p>}
      {shown.length === 0 && <p>표시할 타임라인이 없습니다.</p>}
      {shown.map((event) => <div className={work.infoCard} key={event.id}>
        <div className={css.rowBetween}>
          <span><time>{formatTime(event)}</time> <TimelineText time={formatTime(event)} text={event.description} check={event.evidenceData} /></span>
          {incident?.canEdit && <div className={css.smallActions}>
            <button className={styles.button} type="button" disabled={busy} onClick={() => setMode({ kind: "update", event })}>수정</button>
            <button className={styles.button} type="button" disabled={busy} onClick={() => setMode({ kind: "exclude", event })}>제외</button>
          </div>}
        </div>
        {mode && mode.kind !== "add" && mode.event.id === event.id &&
          <TimelineForm key={`${mode.kind}-${event.id}`} mode={mode} busy={busy} onSubmit={(body) => void submit(body)} onCancel={() => setMode(undefined)} />}
      </div>)}
    </section>
    {incident?.canEdit && <section className={work.panel}>
      <h2>항목 추가</h2>
      {mode?.kind === "add"
        ? <TimelineForm key="add" mode={mode} busy={busy} onSubmit={(body) => void submit(body)} onCancel={() => setMode(undefined)} />
        : <div className={styles.actions}><button className={styles.button} type="button" disabled={busy} onClick={() => setMode({ kind: "add" })}>항목 추가</button></div>}
    </section>}
  </Shell>;
}

// 분류 출처 이름표. 주인은 백엔드 EvidenceFile(classification_source)이고 응답에 이름이 없어 사본을 둔다. 바꾸면 같이 고친다.
const classificationSourceLabels: Record<string, string> = { CUSTOMER: "고객 업로드", EMPLOYEE: "담당자 확정" };

export function ClassificationRow({ file, suggestion, canEdit, busy, onSave }: {
  file: NonNullable<ReviewScreen["result"]>["documents"]["evidenceFiles"][number];
  suggestion?: NonNullable<ReviewScreen["result"]>["documents"]["classifications"][number];
  canEdit: boolean; busy: boolean; onSave: (body: SaveBody) => Promise<boolean>;
}) {
  const [documentType, setDocumentType] = useState(file.documentType ?? documentTypes[0]);
  const [reason, setReason] = useState("");
  const ready = !busy && reason.trim() !== "" && documentType !== file.documentType;

  return <div className={work.infoCard}>
    <strong>{file.documentType ? documentTypeLabel(file.documentType) : "미분류 증빙"}</strong>
    <p>분류 출처 {file.classificationSource ? (classificationSourceLabels[file.classificationSource] ?? file.classificationSource) : "없음"} · 증빙 버전 {file.evidenceVersionId}</p>
    {suggestion && <p>AI 제안 {documentTypeLabel(suggestion.suggestedType)}{suggestion.reason && ` · ${suggestion.reason}`}</p>}
    {canEdit && <>
      <label className={form.field}>서류 종류 <select value={documentType} onChange={(event) => setDocumentType(event.target.value)}>
        {documentTypes.map((type) => <option key={type} value={type}>{documentTypeLabel(type)}</option>)}</select></label>
      <label className={form.field}>사유
        <textarea rows={2} value={reason} onChange={(event) => setReason(event.target.value)} /></label>
      <div className={styles.actions}>
        <button className={styles.primary} type="button" disabled={!ready} onClick={() => void onSave({
          reviewType: "CLASSIFICATION", action: "UPDATE", payload: { evidenceFileId: file.evidenceFileId, documentType }, reason: reason.trim(),
        }).then((saved) => saved && setReason(""))}>분류 변경 저장</button>
      </div>
    </>}
  </div>;
}

export function LiveClassification({ incidentId }: { incidentId: string }) {
  const screen = useReviewScreen(incidentId);
  const { result, incident, busy } = screen;
  const files = result?.documents.evidenceFiles ?? [];

  return <Shell incidentId={incidentId} title="증빙자료 분류 수정" screen={screen}>
    <section className={work.panel}>
      <h2>증빙 자료</h2>
      {incident && !incident.canEdit && <p>담당 직원만 고칠 수 있습니다.</p>}
      {files.length === 0 && <p>등록된 증빙 자료가 없습니다.</p>}
      {files.map((file) => <ClassificationRow key={`${file.evidenceFileId}-${file.documentType}`} file={file}
        suggestion={result?.documents.classifications.find((item) => item.evidenceFileId === file.evidenceFileId)}
        canEdit={incident?.canEdit ?? false} busy={busy} onSave={(body) => screen.save(body, "분류를 변경했습니다.")} />)}
    </section>
  </Shell>;
}

export function DiscrepancyRow({ item, canEdit, busy, onSave }: {
  item: IncidentAnalysis["discrepancies"][number]; canEdit: boolean; busy: boolean; onSave: (body: SaveBody) => Promise<boolean>;
}) {
  const [confirmedValue, setConfirmedValue] = useState(item.confirmedValue ?? item.aiValue);
  const [reason, setReason] = useState("");
  const resolved = item.reviewStatus === "RESOLVED";
  const ready = !busy && reason.trim() !== "" && confirmedValue.trim() !== "";

  return <div className={work.infoCard}>
    <strong>{item.aiValue}</strong>
    <p>{reviewLabels[item.reviewStatus] ?? item.reviewStatus}</p>
    {resolved && <p>확정값 {item.confirmedValue}{item.reason && ` · 사유 ${item.reason}`}</p>}
    {canEdit && <>
      <label className={form.field}>확정값
        <input value={confirmedValue} onChange={(event) => setConfirmedValue(event.target.value)} /></label>
      <label className={form.field}>사유
        <textarea rows={2} value={reason} onChange={(event) => setReason(event.target.value)} /></label>
      <div className={styles.actions}>
        <button className={styles.primary} type="button" disabled={!ready} onClick={() => void onSave({
          reviewType: "DISCREPANCY", action: "RESOLVE", payload: { discrepancyId: item.discrepancyId, confirmedValue: confirmedValue.trim() }, reason: reason.trim(),
        }).then((saved) => saved && setReason(""))}>{resolved ? "다시 확정" : "확정 저장"}</button>
      </div>
    </>}
  </div>;
}

export function LiveDiscrepancy({ incidentId }: { incidentId: string }) {
  const screen = useReviewScreen(incidentId);
  const { result, incident, busy } = screen;
  const items = result?.analysis.discrepancies ?? [];

  return <Shell incidentId={incidentId} title="증빙 불일치 확정" screen={screen}>
    <section className={work.panel}>
      <h2>확인 필요 항목</h2>
      {incident && !incident.canEdit && <p>담당 직원만 고칠 수 있습니다.</p>}
      {items.length === 0 && <p>확인 필요 항목이 없습니다.</p>}
      {items.map((item) => <DiscrepancyRow key={`${item.discrepancyId}-${item.reviewStatus}-${item.confirmedValue}`} item={item}
        canEdit={incident?.canEdit ?? false} busy={busy} onSave={(body) => screen.save(body, "불일치를 확정했습니다.")} />)}
    </section>
  </Shell>;
}
