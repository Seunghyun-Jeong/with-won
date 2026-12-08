"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { analysisHref } from "../../analysis-routes";
import {
  conflictMessage, createAiJob, documentTypeLabel, EmployeeApiError, employeeRequest, errorState, getAiJob, jobTypeLabel,
  type AiJobStatus, type IncidentAnalysis,
} from "../../employee-service";
import styles from "../../page.module.css";
import form from "../compensation-review-ui/compensation-confirm.module.css";
import { ActionLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { TimelineList } from "./analysis-findings";
import { jobLabels, useAnalysisData, useIncidentVersion } from "./live-analysis";
import { PendingChanges, useChangeReview } from "./pending-changes";
import css from "./review.module.css";

const pollMs = 3000;
const isActive = (status: string) => status === "QUEUED" || status === "RUNNING";
const isFinished = (status: string) => status === "DONE" || status === "FAILED";
// 타임라인과 사건 요약은 따로 고르지 않고 재분석 한 번에 같이 요청한다.
const reanalysisTypes = ["TIMELINE", "SUMMARY"] as const;
type TrackedJob = { jobId: number; jobType: string };

// 백엔드 AiJobService.selectChosen이 거절하는 서류를 같은 기준으로 미리 막는다. 고를 수 있으면 undefined.
function unavailableReason(file: { documentType: string | null; evidenceVersionId: number }, jobs: IncidentAnalysis["jobs"]) {
  if (file.documentType === "ID_CARD") return "신분증은 분석에 넣지 않습니다";
  const read = jobs.filter((job) => job.jobType === "READ" && job.evidenceVersionId === file.evidenceVersionId)
    .reduce<IncidentAnalysis["jobs"][number] | undefined>((latest, job) => !latest || job.jobId > latest.jobId ? job : latest, undefined);
  if (!read) return "아직 읽지 않음";
  if (read.jobStatus === "DONE") return undefined;
  return read.jobStatus === "FAILED" ? "읽지 못한 서류" : "읽는 중";
}

export function LiveReanalysis({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const { result, error: loadError, revision, reload } = useAnalysisData(incidentId, true);
  const [incident, setIncident] = useIncidentVersion(incidentId, revision);
  const changeReview = useChangeReview({ incidentId, incident, setIncident, reload });
  const [scope, setScope] = useState<"CASE" | "EVIDENCE">("CASE");
  const [evidenceVersionIds, setEvidenceVersionIds] = useState<number[]>([]);
  const [instruction, setInstruction] = useState("");
  const [tracked, setTracked] = useState<TrackedJob[]>([]);
  const [polled, setPolled] = useState<Record<number, AiJobStatus>>({});
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  // 같은 요청을 다시 보낼 때(네트워크 오류) 같은 키를 쓰려고 남겨 둔다. 폼이 바뀌면 지운다.
  const idempotencyKey = useRef<string | undefined>(undefined);

  const jobs = result?.analysis.jobs ?? [];
  // 이번에 요청한 작업과, 화면을 다시 열었을 때 진행 중인 타임라인/사건 요약 작업을 같이 추적한다.
  const shown = [...tracked];
  for (const job of jobs) {
    if (isActive(job.jobStatus) && (reanalysisTypes as readonly string[]).includes(job.jobType) && !shown.some((item) => item.jobId === job.jobId)) shown.push(job);
  }
  // 끝난 것으로 이미 확인한 작업은 다시 조회하지 않는다. 다시 요청(EMP-08)하면 polled에서 지워 다시 조회한다.
  const watchKey = shown.filter((item) => !(polled[item.jobId] && isFinished(polled[item.jobId].jobStatus))).map((item) => item.jobId).join(",");

  useEffect(() => {
    if (!watchKey) return;
    const ids = watchKey.split(",").map(Number);
    const controller = new AbortController();
    let timer: ReturnType<typeof setTimeout>;
    const poll = () => {
      Promise.all(ids.map((id) => getAiJob(id, controller.signal))).then((statuses) => {
        setPolled((current) => ({ ...current, ...Object.fromEntries(statuses.map((status) => [status.jobId, status])) }));
        if (statuses.some((status) => isFinished(status.jobStatus))) reload();
        if (statuses.some((status) => isActive(status.jobStatus))) timer = setTimeout(poll, pollMs);
        else setTracked([]);
      }).catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        const state = errorState(problem);
        if (state !== "error") router.replace(`/incidents/status?state=${state}`);
        else setMessage("작업 상태를 확인하지 못했습니다. 화면을 새로 열어 주세요.");
      });
    };
    timer = setTimeout(poll, 0);
    return () => {
      controller.abort();
      clearTimeout(timer);
    };
    // reload는 매 렌더마다 새로 만들어지므로 의존성에서 뺀다. 같은 작업을 다시 조회하지 않게 watchKey만 기준으로 한다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [watchKey, router]);

  function track(job: TrackedJob) {
    setPolled((current) => Object.fromEntries(Object.entries(current).filter(([id]) => Number(id) !== job.jobId)));
    setTracked((current) => [...current.filter((item) => item.jobId !== job.jobId), job]);
  }

  // 409는 다른 곳에서 사건이 바뀐 것이라 최신 상태를 다시 읽고, 인증 오류는 상태 화면으로 보낸다.
  function fail(problem: unknown, fallback: string, conflict = conflictMessage, prefix = "") {
    if (problem instanceof EmployeeApiError && problem.status === 409) {
      setMessage(prefix + (problem.serverMessage ?? conflict));
      idempotencyKey.current = undefined;
      reload();
    } else if (problem instanceof EmployeeApiError && problem.status === 400) {
      setMessage(prefix + (problem.serverMessage ?? "요청 내용을 확인해 주세요."));
      idempotencyKey.current = undefined;
    } else if (errorState(problem) !== "error") {
      router.replace(`/incidents/status?state=${errorState(problem)}`);
    } else {
      // 네트워크 오류면 서버가 받았는지 알 수 없어 키를 남겨 두고 같은 키로 다시 보낸다.
      if (problem instanceof EmployeeApiError) idempotencyKey.current = undefined;
      setMessage(prefix + fallback);
    }
  }

  async function submit() {
    if (!incident || busy) return;
    const key = idempotencyKey.current ??= crypto.randomUUID();
    setBusy(true);
    setMessage("");
    // 두 요청 모두 같은 키 뒤에 작업 종류를 붙여 보낸다. 네트워크 오류로 다시 보내면 같은 키라 서버가 같은 작업을 돌려주므로, 성공한 쪽을 가려내지 않고 둘 다 다시 보낸다.
    const failures: { jobType: string; problem: unknown }[] = [];
    for (const jobType of reanalysisTypes) {
      try {
        const { jobId } = await createAiJob(incidentId, `${key}:${jobType}`, {
          jobType, scope, version: incident.version,
          ...(scope === "EVIDENCE" && { evidenceVersionIds: chosen }),
          ...(instruction.trim() && { instruction: instruction.trim() }),
        });
        track({ jobId, jobType });
      } catch (problem) {
        failures.push({ jobType, problem });
      }
    }
    if (failures.length === 0) {
      idempotencyKey.current = undefined;
      setMessage("재분석을 요청했습니다.");
    } else {
      const [{ jobType, problem }] = failures;
      fail(problem, "재분석 요청을 처리하지 못했습니다.", conflictMessage, failures.length < reanalysisTypes.length ? `${jobTypeLabel(jobType)} 요청만 실패했습니다. ` : "");
    }
    reload();
    setBusy(false);
  }

  async function retry(job: TrackedJob) {
    setBusy(true);
    setMessage("");
    try {
      await employeeRequest(`employee/jobs/${job.jobId}/retry`, { method: "POST" });
      track(job);
      reload();
    } catch (problem) {
      fail(problem, "다시 요청을 처리하지 못했습니다.", "다시 돌릴 수 없는 작업입니다.");
    } finally {
      setBusy(false);
    }
  }

  function edit(change: () => void) {
    idempotencyKey.current = undefined;
    change();
  }

  if (!result || !incident) return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail="AI 검토" title="AI 재분석" />
    {loadError ? <p role="alert">{loadError}</p> : <p role="status">분석 정보를 불러오는 중입니다.</p>}
  </main>;

  const { analysis, documents } = result;
  const selectable = new Set(documents.evidenceFiles.filter((file) => !unavailableReason(file, jobs)).map((file) => file.evidenceVersionId));
  const chosen = evidenceVersionIds.filter((id) => selectable.has(id));
  const reading = jobs.some((job) => job.jobType === "READ" && isActive(job.jobStatus));
  const blocked = scope === "CASE" && reading;
  const ready = !busy && !changeReview.busy && !blocked && incident.canEdit && (scope === "CASE" || chosen.length > 0);

  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail="AI 검토" title="AI 재분석">
      <div className={css.smallActions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>
        <ActionLink href={analysisHref(incidentId)}>AI 자료 분석</ActionLink></div>
    </WorkspaceTitle>
    {(message || changeReview.message || loadError) && <p role="status">{message || changeReview.message || loadError}</p>}

    <section className={work.panel}>
      <h2>재분석 요청</h2>
      {!incident.canEdit ? <p>담당 직원만 재분석을 요청할 수 있습니다.</p> : <>
        <label className={form.field}>범위 <select value={scope} onChange={(event) => edit(() => setScope(event.target.value as typeof scope))}>
          <option value="CASE">사건 전체</option><option value="EVIDENCE">선택 서류</option></select></label>
        {scope === "EVIDENCE" && <fieldset className={form.choices}>
          <legend>대상 서류</legend>
          {documents.evidenceFiles.length === 0 && <p>선택할 서류가 없습니다.</p>}
          {documents.evidenceFiles.length > 0 && selectable.size === 0 && <p>분석에 넣을 수 있는 서류가 없습니다.</p>}
          {documents.evidenceFiles.map((file) => <label key={file.evidenceVersionId}>
            <input type="checkbox" checked={chosen.includes(file.evidenceVersionId)} disabled={!selectable.has(file.evidenceVersionId)}
              onChange={(event) => edit(() => setEvidenceVersionIds((current) => event.target.checked
                ? [...current, file.evidenceVersionId] : current.filter((id) => id !== file.evidenceVersionId)))} />
            {file.documentType ? documentTypeLabel(file.documentType) : "미분류 증빙"} (증빙 버전 {file.evidenceVersionId})
            {!selectable.has(file.evidenceVersionId) && ` · ${unavailableReason(file, jobs)}`}
          </label>)}
        </fieldset>}
        {blocked && <p>서류를 읽는 중이라 사건 전체 재분석은 읽기가 끝난 뒤에 요청할 수 있습니다.</p>}
        <label className={form.field}>요청 메모 (선택)
          <textarea rows={3} maxLength={1000} value={instruction} onChange={(event) => edit(() => setInstruction(event.target.value))} />
        </label>
        <div className={styles.actions}>
          <button className={styles.primary} type="button" disabled={!ready} onClick={() => void submit()}>재분석 요청</button>
        </div>
      </>}
    </section>

    <div className={work.columns}>
      <section className={work.panel}>
        <h2>분석 작업</h2>
        {shown.map((item) => {
          const status = polled[item.jobId];
          return <p role="status" key={item.jobId}>
            {jobTypeLabel(item.jobType)} · {jobLabels[status?.jobStatus ?? "QUEUED"]}{status?.failureReason && ` · ${status.failureReason}`}
          </p>;
        })}
        {jobs.length === 0 && <p>분석 작업이 없습니다.</p>}
        {jobs.map((job) => <div className={work.infoCard} key={job.jobId}>
          <div className={css.rowBetween}><strong>{jobTypeLabel(job.jobType)} · {jobLabels[job.jobStatus] ?? job.jobStatus}</strong>
            {job.jobStatus === "FAILED" && incident.canEdit && <button className={styles.button} type="button" disabled={busy || changeReview.busy}
              onClick={() => void retry(job)}>다시 요청</button>}
          </div>
          {job.failureReason && <p>{job.failureReason}</p>}
        </div>)}
      </section>
      <section className={work.panel}>
        <h2>현재 사건 타임라인</h2>
        <TimelineList events={analysis.events} incidentId={incidentId} />
      </section>
    </div>

    <PendingChanges incidentId={incidentId} changes={analysis.changes} canEdit={incident.canEdit}
      busy={busy || changeReview.busy} onReview={changeReview.review} />

    <div className={styles.actions}><ActionLink href={analysisHref(incidentId, "history")}>AI 분석 변경 이력</ActionLink>
      <ActionLink href={`/incidents/${encodeURIComponent(incidentId)}#analysis-timeline`}>사건 타임라인</ActionLink></div>
  </main>;
}
