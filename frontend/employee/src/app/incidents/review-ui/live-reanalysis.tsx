"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { analysisHref } from "../../analysis-routes";
import {
  conflictMessage, createAiJob, EmployeeApiError, employeeRequest, errorState, getAiJob, getEmployeeIncident, getIncidentAnalysis,
  reviewAiChange, type AiJobStatus, type IncidentAnalysis,
} from "../../employee-service";
import styles from "../../page.module.css";
import form from "../compensation-review-ui/compensation-confirm.module.css";
import { dateTime } from "../supplement-ui/supplement-confirm";
import { ActionLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { SummarySentences, TimelineList } from "./analysis-findings";
import { jobLabels, useAnalysisData } from "./live-analysis";
import css from "./review.module.css";

const pollMs = 3000;
const jobTypeLabels: Record<string, string> = { TIMELINE: "타임라인", SUMMARY: "사건 요약", READ: "서류 읽기", DOC_CHECK: "서류 점검", TAGGING: "자율배상 점검 태깅" };
const isActive = (status: string) => status === "QUEUED" || status === "RUNNING";
const isFinished = (status: string) => status === "DONE" || status === "FAILED";

export function LiveReanalysis({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const { result, error: loadError, revision, reload } = useAnalysisData(incidentId, true);
  const [incident, setIncident] = useState<{ version: number; canEdit: boolean }>();
  const [jobType, setJobType] = useState<"TIMELINE" | "SUMMARY">("TIMELINE");
  const [scope, setScope] = useState<"CASE" | "EVIDENCE">("CASE");
  const [evidenceVersionIds, setEvidenceVersionIds] = useState<number[]>([]);
  const [instruction, setInstruction] = useState("");
  const [created, setCreated] = useState<number>();
  const [polled, setPolled] = useState<AiJobStatus>();
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [preview, setPreview] = useState<{ changeId: number; analysis: IncidentAnalysis }>();
  // 같은 요청을 다시 보낼 때(네트워크 오류) 같은 키를 쓰려고 남겨 둔다. 폼이 바뀌면 지운다.
  const idempotencyKey = useRef<string | undefined>(undefined);

  // 사건 version은 EMP-03에서만 받는다. 분석 정보를 다시 읽을 때마다 같이 다시 읽는다.
  useEffect(() => {
    const controller = new AbortController();
    getEmployeeIncident(incidentId, controller.signal, []).then(({ version, permissions }) =>
      setIncident({ version, canEdit: permissions.canEdit })).catch((problem: unknown) => {
      if (!controller.signal.aborted) router.replace(`/incidents/status?state=${errorState(problem)}`);
    });
    return () => controller.abort();
  }, [incidentId, revision, router]);

  const jobs = result?.analysis.jobs ?? [];
  const candidate = created ?? jobs.find((job) => isActive(job.jobStatus) && (job.jobType === "TIMELINE" || job.jobType === "SUMMARY"))?.jobId;
  // 끝난 것으로 이미 확인한 작업은 다시 조회하지 않는다. 다시 요청(EMP-08)하면 polled를 비워 다시 조회한다.
  const watching = candidate !== undefined && !(polled?.jobId === candidate && isFinished(polled.jobStatus)) ? candidate : undefined;

  useEffect(() => {
    if (watching === undefined) return;
    const controller = new AbortController();
    let timer: ReturnType<typeof setTimeout>;
    const poll = () => {
      getAiJob(watching, controller.signal).then((status) => {
        setPolled(status);
        if (isActive(status.jobStatus)) {
          timer = setTimeout(poll, pollMs);
          return;
        }
        setCreated(undefined);
        reload();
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
    // reload는 매 렌더마다 새로 만들어지므로 의존성에서 뺀다. 같은 작업을 다시 조회하지 않게 watching만 기준으로 한다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [watching, router]);

  // 409는 다른 곳에서 사건이 바뀐 것이라 최신 상태를 다시 읽고, 인증 오류는 상태 화면으로 보낸다.
  function fail(problem: unknown, fallback: string, conflict = conflictMessage) {
    if (problem instanceof EmployeeApiError && problem.status === 409) {
      setMessage(conflict);
      idempotencyKey.current = undefined;
      reload();
    } else if (problem instanceof EmployeeApiError && problem.status === 400) {
      setMessage("요청 내용을 확인해 주세요.");
      idempotencyKey.current = undefined;
    } else if (errorState(problem) !== "error") {
      router.replace(`/incidents/status?state=${errorState(problem)}`);
    } else {
      // 네트워크 오류면 서버가 받았는지 알 수 없어 키를 남겨 두고 같은 키로 다시 보낸다.
      if (problem instanceof EmployeeApiError) idempotencyKey.current = undefined;
      setMessage(fallback);
    }
  }

  async function submit() {
    if (!incident || busy) return;
    const key = idempotencyKey.current ??= crypto.randomUUID();
    setBusy(true);
    setMessage("");
    try {
      const { jobId } = await createAiJob(incidentId, key, {
        jobType, scope, version: incident.version,
        ...(scope === "EVIDENCE" && { evidenceVersionIds }),
        ...(instruction.trim() && { instruction: instruction.trim() }),
      });
      idempotencyKey.current = undefined;
      setPolled(undefined);
      setCreated(jobId);
      setMessage("재분석을 요청했습니다.");
      reload();
    } catch (problem) {
      fail(problem, "재분석 요청을 처리하지 못했습니다.");
    } finally {
      setBusy(false);
    }
  }

  async function retry(jobId: number) {
    setBusy(true);
    setMessage("");
    try {
      await employeeRequest(`employee/jobs/${jobId}/retry`, { method: "POST" });
      setPolled(undefined);
      setCreated(jobId);
      reload();
    } catch (problem) {
      fail(problem, "다시 요청을 처리하지 못했습니다.", "다시 돌릴 수 없는 작업입니다.");
    } finally {
      setBusy(false);
    }
  }

  async function showChange(changeId: number) {
    setMessage("");
    try {
      setPreview({ changeId, analysis: await getIncidentAnalysis(incidentId, new AbortController().signal, changeId) });
    } catch (problem) {
      fail(problem, "변경안 내용을 불러오지 못했습니다.");
    }
  }

  async function review(changeId: number, action: "APPROVE" | "DISMISS") {
    if (!incident || busy) return;
    setBusy(true);
    setMessage("");
    try {
      const { version } = await reviewAiChange(incidentId, { action, changeId, version: incident.version });
      setIncident({ ...incident, version });
      setPreview(undefined);
      setMessage(action === "APPROVE" ? "변경안을 승인했습니다." : "변경안을 무시했습니다.");
      reload();
    } catch (problem) {
      fail(problem, "변경안을 처리하지 못했습니다.");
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
  const reading = jobs.some((job) => job.jobType === "READ" && isActive(job.jobStatus));
  const blocked = scope === "CASE" && reading;
  const ready = !busy && !blocked && incident.canEdit && (scope === "CASE" || evidenceVersionIds.length > 0);
  const watched = polled?.jobId === watching ? polled : undefined;

  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail="AI 검토" title="AI 재분석">
      <div className={css.smallActions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>
        <ActionLink href={analysisHref(incidentId)}>AI 자료 분석</ActionLink></div>
    </WorkspaceTitle>
    {(message || loadError) && <p role="status">{message || loadError}</p>}

    <section className={work.panel}>
      <h2>재분석 요청</h2>
      {!incident.canEdit ? <p>담당 직원만 재분석을 요청할 수 있습니다.</p> : <>
        <label className={form.field}>작업 종류 <select value={jobType} onChange={(event) => edit(() => setJobType(event.target.value as typeof jobType))}>
          <option value="TIMELINE">타임라인</option><option value="SUMMARY">사건 요약</option></select></label>
        <label className={form.field}>범위 <select value={scope} onChange={(event) => edit(() => setScope(event.target.value as typeof scope))}>
          <option value="CASE">사건 전체</option><option value="EVIDENCE">선택 서류</option></select></label>
        {scope === "EVIDENCE" && <fieldset className={form.choices}>
          <legend>대상 서류</legend>
          {documents.evidenceFiles.length === 0 && <p>선택할 서류가 없습니다.</p>}
          {documents.evidenceFiles.map((file) => <label key={file.evidenceVersionId}>
            <input type="checkbox" checked={evidenceVersionIds.includes(file.evidenceVersionId)}
              onChange={(event) => edit(() => setEvidenceVersionIds((current) => event.target.checked
                ? [...current, file.evidenceVersionId] : current.filter((id) => id !== file.evidenceVersionId)))} />
            {file.documentType ?? "미분류 증빙"} (증빙 버전 {file.evidenceVersionId})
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
        {watching !== undefined && <p role="status">
          작업 {watching} · {jobLabels[watched?.jobStatus ?? "QUEUED"]}{watched?.failureReason && ` · ${watched.failureReason}`}
        </p>}
        {jobs.length === 0 && <p>분석 작업이 없습니다.</p>}
        {jobs.map((job) => <div className={work.infoCard} key={job.jobId}>
          <div className={css.rowBetween}><strong>{jobTypeLabels[job.jobType] ?? job.jobType} · {jobLabels[job.jobStatus] ?? job.jobStatus}</strong>
            {job.jobStatus === "FAILED" && incident.canEdit && <button className={styles.button} type="button" disabled={busy}
              onClick={() => void retry(job.jobId)}>다시 요청</button>}
          </div>
          {job.failureReason && <p>{job.failureReason}</p>}
        </div>)}
      </section>
      <section className={work.panel}>
        <h2>현재 사건 타임라인</h2>
        <TimelineList events={analysis.events} />
      </section>
    </div>

    <section className={work.panel}>
      <h2>승인 대기 변경안</h2>
      {analysis.changes.length === 0 && <p>승인 대기 중인 변경안이 없습니다.</p>}
      {analysis.changes.map((change) => <div className={work.infoCard} key={change.changeId}>
        <div className={css.rowBetween}>
          <strong>{jobTypeLabels[change.jobType] ?? change.jobType} · {dateTime(change.createdAt)}</strong>
          <div className={css.smallActions}>
            <button className={styles.button} type="button" disabled={busy} onClick={() => void showChange(change.changeId)}>내용 보기</button>
            {incident.canEdit && <>
              <button className={styles.primary} type="button" disabled={busy} onClick={() => void review(change.changeId, "APPROVE")}>변경안 승인</button>
              <button className={styles.button} type="button" disabled={busy} onClick={() => void review(change.changeId, "DISMISS")}>제안 무시</button>
            </>}
          </div>
        </div>
        {preview?.changeId === change.changeId && (change.jobType === "SUMMARY"
          ? <SummarySentences summary={preview.analysis.summary} /> : <TimelineList events={preview.analysis.events} />)}
      </div>)}
    </section>

    <div className={styles.actions}><ActionLink href={analysisHref(incidentId, "history")}>AI 분석 변경 이력</ActionLink>
      <ActionLink href={analysisHref(incidentId, "timeline")}>사건 타임라인</ActionLink></div>
  </main>;
}
