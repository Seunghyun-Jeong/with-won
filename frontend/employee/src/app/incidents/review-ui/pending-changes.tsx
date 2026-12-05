"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  conflictMessage, EmployeeApiError, errorState, getIncidentAnalysis, saveReviewAction, type IncidentAnalysis,
} from "../../employee-service";
import styles from "../../page.module.css";
import { dateTime } from "../supplement-ui/supplement-confirm";
import work from "../workspace.module.css";
import { NeedsCheckFindings, SummarySentences, TimelineList } from "./analysis-findings";
import { jobTypeLabels } from "./live-analysis";
import css from "./review.module.css";

type Incident = { version: number; canEdit: boolean };
type Changes = IncidentAnalysis["changes"];

// 승인 대기 변경안의 승인/무시(EMP-09 AI_CHANGE). 재분석 화면과 근거 승인 화면이 같이 쓴다.
export function useChangeReview({ incidentId, incident, setIncident, reload }: {
  incidentId: string; incident: Incident | undefined; setIncident: (incident: Incident) => void; reload: () => void;
}) {
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");

  async function review(changeId: number, action: "APPROVE" | "DISMISS") {
    if (!incident || busy) return;
    setBusy(true);
    setMessage("");
    try {
      const { version } = await saveReviewAction(incidentId, { reviewType: "AI_CHANGE", action, payload: { changeId }, version: incident.version });
      setIncident({ ...incident, version });
      setMessage(action === "APPROVE" ? "변경안을 승인했습니다." : "변경안을 무시했습니다.");
      reload();
    } catch (problem) {
      // 409는 다른 곳에서 사건이 바뀐 것이라 최신 상태를 다시 읽고, 인증 오류는 상태 화면으로 보낸다.
      if (problem instanceof EmployeeApiError && problem.status === 409) {
        setMessage(conflictMessage);
        reload();
      } else if (errorState(problem) !== "error") {
        router.replace(`/incidents/status?state=${errorState(problem)}`);
      } else {
        setMessage("변경안을 처리하지 못했습니다.");
      }
    } finally {
      setBusy(false);
    }
  }

  return { busy, message, review };
}

export function PendingChanges({ incidentId, changes, canEdit, busy, onReview, autoOpen = false }: {
  incidentId: string; changes: Changes; canEdit: boolean; busy: boolean;
  onReview: (changeId: number, action: "APPROVE" | "DISMISS") => void; autoOpen?: boolean;
}) {
  const router = useRouter();
  const [opened, setOpened] = useState<Record<number, IncidentAnalysis>>({});
  const [error, setError] = useState("");

  function load(changeId: number, signal: AbortSignal) {
    return getIncidentAnalysis(incidentId, signal, changeId).then((analysis) => {
      setError("");
      setOpened((current) => ({ ...current, [changeId]: analysis }));
    }).catch((problem: unknown) => {
      if (signal.aborted) return;
      const state = errorState(problem);
      if (state !== "error") router.replace(`/incidents/status?state=${state}`);
      else setError("변경안 내용을 불러오지 못했습니다.");
    });
  }

  const changeKey = changes.map(({ changeId }) => changeId).join(",");
  useEffect(() => {
    if (!autoOpen || !changeKey) return;
    const controller = new AbortController();
    for (const id of changeKey.split(",")) void load(Number(id), controller.signal);
    return () => controller.abort();
    // load는 매 렌더마다 새로 만들어지므로 의존성에서 뺀다. 변경안 목록이 바뀔 때만 다시 읽는다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [autoOpen, changeKey]);

  return <section className={work.panel}>
    <h2>승인 대기 변경안</h2>
    {error && <p role="alert">{error}</p>}
    {changes.length === 0 && <p>승인 대기 중인 변경안이 없습니다.</p>}
    {changes.map((change) => {
      const content = opened[change.changeId];
      return <div className={work.infoCard} key={change.changeId}>
        <div className={css.rowBetween}>
          <strong>{jobTypeLabels[change.jobType] ?? change.jobType} · {dateTime(change.createdAt)}</strong>
          <div className={css.smallActions}>
            {!autoOpen && <button className={styles.button} type="button" disabled={busy}
              onClick={() => void load(change.changeId, new AbortController().signal)}>내용 보기</button>}
            {canEdit && <>
              <button className={styles.primary} type="button" disabled={busy} onClick={() => onReview(change.changeId, "APPROVE")}>변경안 승인</button>
              <button className={styles.button} type="button" disabled={busy} onClick={() => onReview(change.changeId, "DISMISS")}>제안 무시</button>
            </>}
          </div>
        </div>
        {content && <>
          <NeedsCheckFindings analysis={content} incidentId={incidentId} jobType={change.jobType} />
          {change.jobType === "SUMMARY"
            ? <SummarySentences summary={content.summary} incidentId={incidentId} />
            : <TimelineList events={content.events} incidentId={incidentId} />}
        </>}
      </div>;
    })}
  </section>;
}
