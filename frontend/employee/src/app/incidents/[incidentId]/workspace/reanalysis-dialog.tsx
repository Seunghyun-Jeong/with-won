"use client";

import { useEffect, useRef, useState, type FormEvent } from "react";
import { createAiJob, documentTypeLabel } from "../../../employee-service";
import { Message, useMutation, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";

const isActive = (status: string) => status === "QUEUED" || status === "RUNNING";

// 사건 상세에서 바로 재분석을 요청하는 팝업. 요청만 보내고 닫으며, 작업 진행은 AnalysisSection이 지켜본다.
export function ReanalysisDialog({ data, onClose, onRequested }: {
  data: CaseData; onClose: () => void; onRequested: (jobId: number) => void;
}) {
  const { incidentId, summary, analysis, documents } = data;
  const ref = useRef<HTMLDialogElement>(null);
  // 네트워크 오류로 다시 보낼 때 같은 키를 써서 작업이 두 번 생기지 않게 한다. 입력이 바뀌면 새 요청이라 지운다.
  const idempotencyKey = useRef<string>(undefined);
  const [jobType, setJobType] = useState<"TIMELINE" | "SUMMARY">("TIMELINE");
  const [scope, setScope] = useState<"CASE" | "EVIDENCE">("CASE");
  const [evidenceVersionIds, setEvidenceVersionIds] = useState<number[]>([]);
  const [instruction, setInstruction] = useState("");
  const mutation = useMutation(data.reload);
  const files = documents?.evidenceFiles ?? [];

  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);

  function edit(change: () => void) {
    idempotencyKey.current = undefined;
    change();
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const key = idempotencyKey.current ??= crypto.randomUUID();
    let jobId: number | undefined;
    const sent = await mutation.run(async () => {
      ({ jobId } = await createAiJob(incidentId, key, {
        jobType, scope, version: summary.version,
        ...(scope === "EVIDENCE" && { evidenceVersionIds }),
        ...(instruction.trim() && { instruction: instruction.trim() }),
      }));
    }, "재분석을 요청했습니다.");
    if (sent && jobId !== undefined) onRequested(jobId);
  }

  // 서류를 읽는 중에는 사건 전체 재분석이 읽기 결과를 빠뜨리므로 서버도 막는다. 미리 버튼을 막고 이유를 보여 준다.
  const reading = analysis?.jobs.some((job) => job.jobType === "READ" && isActive(job.jobStatus)) ?? false;
  const blocked = scope === "CASE" && reading;
  const ready = !blocked && (scope === "CASE" || evidenceVersionIds.length > 0);

  return <dialog ref={ref} className={css.dialog} aria-labelledby="reanalysis-title" onCancel={(event) => { event.preventDefault(); onClose(); }}>
    <form onSubmit={(event) => void submit(event)}>
      <div className={css.dialogHead}>
        <h2 id="reanalysis-title">AI 재분석 요청</h2>
        <button type="button" aria-label="닫기" onClick={onClose}>×</button>
      </div>
      <Message message={mutation.message} />
      <label className={css.field}>작업 종류
        <select value={jobType} onChange={(event) => edit(() => setJobType(event.target.value as typeof jobType))}>
          <option value="TIMELINE">타임라인</option><option value="SUMMARY">사건 요약</option>
        </select>
      </label>
      <label className={css.field}>범위
        <select value={scope} onChange={(event) => edit(() => setScope(event.target.value as typeof scope))}>
          <option value="CASE">사건 전체</option><option value="EVIDENCE">선택 서류</option>
        </select>
      </label>
      {scope === "EVIDENCE" && <fieldset className={css.field}>
        <legend>대상 서류</legend>
        {files.length === 0 ? <small>선택할 서류가 없습니다.</small> : <div className={css.checkColumn}>
          {files.map((file) => <label key={file.evidenceVersionId}>
            <input type="checkbox" checked={evidenceVersionIds.includes(file.evidenceVersionId)}
              onChange={(event) => edit(() => setEvidenceVersionIds((current) => event.target.checked
                ? [...current, file.evidenceVersionId] : current.filter((id) => id !== file.evidenceVersionId)))} />
            {file.documentType ? documentTypeLabel(file.documentType) : "미분류 증빙"} (증빙 버전 {file.evidenceVersionId})
          </label>)}
        </div>}
      </fieldset>}
      {blocked && <p className={css.note}>서류를 읽는 중이라 사건 전체 재분석은 읽기가 끝난 뒤에 요청할 수 있습니다.</p>}
      <label className={css.field}>요청 메모 (선택)
        <textarea rows={3} maxLength={1000} value={instruction} onChange={(event) => edit(() => setInstruction(event.target.value))}
          placeholder="예: 송금 시각을 은행 거래기록 기준으로 다시 확인해 주세요." />
      </label>
      <div className={css.actions}>
        <button type="button" className={css.secondary} onClick={onClose}>취소</button>
        <button type="submit" className={css.primary} disabled={!ready || mutation.busy}>확인</button>
      </div>
    </form>
  </dialog>;
}
