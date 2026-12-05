"use client";

import { analysisHref } from "../../analysis-routes";
import styles from "../../page.module.css";
import { ActionLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { NeedsCheckFindings } from "./analysis-findings";
import { useAnalysisData, useIncidentVersion } from "./live-analysis";
import { PendingChanges, useChangeReview } from "./pending-changes";
import css from "./review.module.css";

export function LiveApproval({ incidentId }: { incidentId: string }) {
  const { result, error: loadError, revision, reload } = useAnalysisData(incidentId, true);
  const [incident, setIncident] = useIncidentVersion(incidentId, revision);
  const { busy, message, review } = useChangeReview({ incidentId, incident, setIncident, reload });

  const title = (
    <WorkspaceTitle trail="AI 검토" title="AI 근거 검토·승인">
      <div className={css.smallActions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>
        <ActionLink href={analysisHref(incidentId)}>AI 자료 분석</ActionLink></div>
    </WorkspaceTitle>
  );

  if (!result || !incident) return <main className={`${styles.main} ${work.compactPage}`}>
    {title}
    {loadError ? <p role="alert">{loadError}</p> : <p role="status">분석 정보를 불러오는 중입니다.</p>}
  </main>;

  return <main className={`${styles.main} ${work.compactPage}`}>
    {title}
    <p>원본에서 근거를 확인하고, AI 결과를 심사에 반영할지 정합니다. 승인과 무시는 변경안 단위로 처리됩니다.</p>
    {(message || loadError) && <p role="status">{message || loadError}</p>}
    <PendingChanges incidentId={incidentId} changes={result.analysis.changes} canEdit={incident.canEdit}
      busy={busy} onReview={review} autoOpen />
    <section className={work.panel}>
      <h2>지금 반영된 결과의 확인 필요 근거</h2>
      <NeedsCheckFindings analysis={result.analysis} incidentId={incidentId} />
    </section>
    <div className={styles.actions}><ActionLink href={analysisHref(incidentId, "reanalysis")}>AI 재분석</ActionLink>
      <ActionLink href={analysisHref(incidentId, "history")}>AI 분석 변경 이력</ActionLink></div>
  </main>;
}
