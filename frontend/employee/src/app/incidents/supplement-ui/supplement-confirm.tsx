"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  conflictMessage, createSupplementRequest, EmployeeApiError, errorState, getEmployeeIncident,
  type IncidentSummary, type SupplementRequestSummary,
} from "../../employee-service";
import { applicationStatusLabel, compensationClosedStatuses, refundAfterSubmissionStatuses, refundClosedStatuses } from "../../incident-data";
import styles from "../../page.module.css";
import css from "../compensation-review-ui/compensation-confirm.module.css";
import { ActionLink, InfoCard, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";

export const typeLabels = { REFUND: "환급", COMPENSATION: "자율배상" } as const;
export const requestStatusLabels: Record<string, string> = { SENT: "재제출 대기", RESPONDED: "답변 받음" };
const defaultDueNotice = "발송일로부터 14일(서버 기본값)";

type Application = NonNullable<IncidentSummary["applications"]>[number];

export const dateTime = (value: string | null) => (value ? value.slice(0, 16).replace("T", " ") : "없음");
export const targetLabel = ({ refundTarget, compensationTarget }: SupplementRequestSummary) =>
  [refundTarget && "환급", compensationTarget && "자율배상"].filter(Boolean).join("·");

// 백엔드는 신청 상태를 검사하지 않아 화면이 막는다. 보완 대기 중인 신청에는 추가 요청을 허용한다.
function selectable(application: Application) {
  if (application.status === "DRAFT") return false;
  return application.applicationType === "REFUND"
    ? !refundAfterSubmissionStatuses.includes(application.status) && !refundClosedStatuses.includes(application.status)
    : !compensationClosedStatuses.includes(application.status);
}

export function SupplementConfirm({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const [incident, setIncident] = useState<IncidentSummary>();
  const [reloadKey, setReloadKey] = useState(0);
  const [now] = useState(() => Date.now());
  const [message, setMessage] = useState("");
  const [selected, setSelected] = useState<number[]>([]);
  const [item, setItem] = useState("");
  const [guide, setGuide] = useState("");
  const [due, setDue] = useState("");
  const [idempotencyKey, setIdempotencyKey] = useState<string>();
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    getEmployeeIncident(incidentId, controller.signal, ["SUPPLEMENTS"]).then((loaded) => {
      if (!loaded.applications) {
        router.replace(`/incidents/status?state=${errorState(new EmployeeApiError(403))}`);
        return;
      }
      setIncident(loaded);
    }).catch((error: unknown) => {
      if (controller.signal.aborted) return;
      router.replace(`/incidents/status?state=${errorState(error)}`);
    });
    return () => controller.abort();
  }, [incidentId, router, reloadKey]);

  const back = <ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>;
  if (!incident?.applications) return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title="보완 요청·재제출" />
    <p role="status">보완 요청 내용을 불러오는 중입니다.</p>
  </main>;

  const { applications } = incident;
  const requests = incident.supplementRequests ?? [];
  const canWrite = incident.permissions.canEdit;
  const chosen = applications.filter(({ applicationId }) => selected.includes(applicationId));
  const chosenLabel = chosen.map(({ applicationType }) => typeLabels[applicationType]).join("·");
  const ready = chosen.length > 0 && item.trim() !== "" && guide.trim() !== "";
  const confirming = idempotencyKey !== undefined;

  function toggle(applicationId: number, checked: boolean) {
    setSelected((current) => checked ? [...current, applicationId] : current.filter((id) => id !== applicationId));
  }

  async function send() {
    if (!incident || !idempotencyKey) return;
    setSaving(true);
    setMessage("");
    try {
      await createSupplementRequest(incidentId, idempotencyKey, {
        applicationIds: chosen.map(({ applicationId }) => applicationId),
        title: `${chosenLabel} 서류 보완 요청`, message: guide.trim(), requestedItems: [item.trim()],
        dueDate: due || undefined, version: incident.version,
      });
      setSelected([]);
      setItem("");
      setGuide("");
      setDue("");
      setIdempotencyKey(undefined);
      setMessage("보완 요청을 발송했습니다.");
      setReloadKey((key) => key + 1);
    } catch (error) {
      if (error instanceof EmployeeApiError && error.status === 409) {
        setMessage(conflictMessage);
        setIdempotencyKey(undefined);
        setReloadKey((key) => key + 1);
      } else {
        router.replace(`/incidents/status?state=${errorState(error)}`);
      }
    } finally {
      setSaving(false);
    }
  }

  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail={<span>{incident.incident.incidentNumber}</span>} title="보완 요청·재제출"
      description="절차별로 서류 보완을 요청하고 고객 답변을 확인합니다." />
    {message && <p role="status">{message}</p>}

    <section className={work.panel}>
      <h2>절차별 상태</h2>
      <div className={css.summary}>
        {applications.map(({ applicationId, applicationType, status }) => <InfoCard key={applicationId}
          label={typeLabels[applicationType]} description={applicationStatusLabel(status) ?? status}
          active={status === "AWAITING_SUPPLEMENT"} />)}
      </div>
    </section>

    <section className={work.panel}>
      <h2>보완 요청 이력</h2>
      <p className={css.meta}>고객이 답하면 그 절차의 남은 요청이 없을 때 시스템이 자동으로 심사로 돌립니다.</p>
      {requests.length === 0 && <p>보낸 보완 요청이 없습니다.</p>}
      {requests.map((request) => {
        const overdue = request.status === "SENT" && request.dueAt !== null && new Date(request.dueAt).getTime() < now;
        return <div key={request.requestId} className={css.line}>
          <p><span className={css.lineName}>{targetLabel(request)}</span> · {requestStatusLabels[request.status] ?? request.status}
            {overdue && <span className={css.mismatch}> · 기한 지남</span>}</p>
          <p>요청 자료: {request.requestedItems.join(", ") || "없음"}</p>
          <p>고객 안내문: {request.message}</p>
          <p className={css.meta}>발송 {dateTime(request.sentAt)} · 기한 {dateTime(request.dueAt)}</p>
          {request.responses.map((response) => <div key={response.responseId} className={css.confirmBox}>
            <p><span className={css.lineName}>고객 답변</span> · {dateTime(response.submittedAt)}</p>
            <p>{response.message || "답변 메시지 없음"}</p>
            {response.evidenceFiles.length > 0
              ? <ul>{response.evidenceFiles.map((file) => <li key={file.evidenceVersionId}>{file.fileName}</li>)}</ul>
              : <p className={css.meta}>재제출 파일 없음</p>}
          </div>)}
        </div>;
      })}
    </section>

    <section className={work.panel}>
      <h2>새 보완 요청</h2>
      {!canWrite ? <p>담당 직원만 보완 요청을 보낼 수 있습니다.</p>
        : confirming ? <>
          <div className={css.confirmBox}>
            <p><span className={css.lineName}>대상 절차</span> · {chosenLabel}</p>
            <p><span className={css.lineName}>요청 자료</span> · {item.trim()}</p>
            <p><span className={css.lineName}>고객 안내문</span> · {guide.trim()}</p>
            <p><span className={css.lineName}>제출 기한</span> · {due || defaultDueNotice}</p>
          </div>
          <p className={css.note}>발송하면 대상 절차가 보완 대기 상태로 바뀝니다.</p>
          <div className={styles.actions}>
            <button className={styles.button} type="button" disabled={saving} onClick={() => setIdempotencyKey(undefined)}>돌아가기</button>
            <button className={styles.primary} type="button" disabled={saving} onClick={send}>{saving ? "발송하는 중" : "보완 요청 발송"}</button>
          </div>
        </> : <>
          <fieldset className={css.choices}>
            <legend>대상 절차</legend>
            {applications.map((application) => <label key={application.applicationId}>
              <input type="checkbox" checked={selected.includes(application.applicationId)} disabled={!selectable(application)}
                onChange={(event) => toggle(application.applicationId, event.target.checked)} />
              {typeLabels[application.applicationType]}
              {!selectable(application) && <span className={css.meta}>({applicationStatusLabel(application.status)})</span>}
            </label>)}
          </fieldset>
          <label className={css.field}>요청 자료
            <input value={item} onChange={(event) => setItem(event.target.value)} />
          </label>
          <label className={css.field}>고객 안내문
            <textarea rows={4} value={guide} onChange={(event) => setGuide(event.target.value)} />
          </label>
          <label className={css.field}>제출 기한 (선택)
            <input type="date" value={due} onChange={(event) => setDue(event.target.value)} />
            {!due && <span className={css.meta}>비우면 {defaultDueNotice}으로 정해집니다.</span>}
          </label>
          <div className={styles.actions}>
            <button className={styles.primary} type="button" disabled={!ready} onClick={() => setIdempotencyKey(crypto.randomUUID())}>발송 확인</button>
          </div>
        </>}
    </section>

    <div className={styles.actions}>{back}</div>
  </main>;
}
