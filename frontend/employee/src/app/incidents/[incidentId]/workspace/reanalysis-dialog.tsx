"use client";

import { useEffect, useRef, useState, type FormEvent } from "react";
import { createAiJob } from "../../../employee-service";
import { Message, useMutation, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";

const isActive = (status: string) => status === "QUEUED" || status === "RUNNING";
// 재분석 페이지(live-reanalysis.tsx)와 같이 타임라인과 사건 요약을 따로 고르지 않고 한 번에 요청한다.
const reanalysisTypes = ["TIMELINE", "SUMMARY"] as const;

// 사건 상세에서 바로 재분석을 요청하는 팝업. 요청 메모만 받아 사건 전체 범위로 보내고 닫으며, 작업 진행은 AnalysisSection이 지켜본다.
export function ReanalysisDialog({ data, onClose, onRequested }: {
  data: CaseData; onClose: () => void; onRequested: (jobIds: number[]) => void;
}) {
  const { incidentId, summary, analysis } = data;
  const ref = useRef<HTMLDialogElement>(null);
  // 네트워크 오류로 다시 보낼 때 같은 키를 써서 작업이 두 번 생기지 않게 한다. 메모가 바뀌면 새 요청이라 지운다.
  const idempotencyKey = useRef<string>(undefined);
  const [instruction, setInstruction] = useState("");
  const mutation = useMutation(data.reload);

  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const key = idempotencyKey.current ??= crypto.randomUUID();
    const jobIds: number[] = [];
    const sent = await mutation.run(async () => {
      // 두 요청은 같은 키 뒤에 작업 종류를 붙여 보낸다. 다시 보내도 서버가 이미 만든 작업을 돌려주므로 둘 다 다시 보내면 된다.
      for (const jobType of reanalysisTypes) {
        const { jobId } = await createAiJob(incidentId, `${key}:${jobType}`, {
          jobType, scope: "CASE", version: summary.version,
          ...(instruction.trim() && { instruction: instruction.trim() }),
        });
        jobIds.push(jobId);
      }
    }, "재분석을 요청했습니다.");
    if (sent) onRequested(jobIds);
  }

  // 서류를 읽는 중에는 사건 전체 재분석이 읽기 결과를 빠뜨리므로 서버도 막는다. 미리 버튼을 막고 이유를 보여 준다.
  const reading = analysis?.jobs.some((job) => job.jobType === "READ" && isActive(job.jobStatus)) ?? false;

  return <dialog ref={ref} className={css.dialog} aria-labelledby="reanalysis-title" onCancel={(event) => { event.preventDefault(); onClose(); }}>
    <form onSubmit={(event) => void submit(event)}>
      <div className={css.dialogHead}>
        <h2 id="reanalysis-title">AI 재분석 요청</h2>
        <button type="button" aria-label="닫기" onClick={onClose}>×</button>
      </div>
      <Message message={mutation.message} />
      {reading && <p className={css.note}>서류를 읽는 중이라 재분석은 읽기가 끝난 뒤에 요청할 수 있습니다.</p>}
      <label className={css.field}>요청 메모 (선택)
        <textarea rows={3} maxLength={1000} value={instruction}
          onChange={(event) => { idempotencyKey.current = undefined; setInstruction(event.target.value); }}
          placeholder="예: 송금 시각을 은행 거래기록 기준으로 다시 확인해 주세요." />
      </label>
      <div className={css.actions}>
        <button type="button" className={css.secondary} onClick={onClose}>취소</button>
        <button type="submit" className={css.primary} disabled={reading || mutation.busy}>확인</button>
      </div>
    </form>
  </dialog>;
}
