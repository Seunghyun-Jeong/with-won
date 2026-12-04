import { notFound } from "next/navigation";
import { isDemo } from "../../../../employee-service";
import styles from "../../../../page.module.css";
import { supplementScreens, type SupplementScreen } from "../../../../supplement-routes";
import { SupplementConfirm } from "../../../supplement-ui/supplement-confirm";
import { SupplementWorkflow } from "../../../supplement-ui/supplement-workflow";
import { ActionLink, WorkspaceTitle } from "../../../workspace";
import work from "../../../workspace.module.css";

export default async function SupplementPage({ params }: PageProps<"/incidents/[incidentId]/supplements/[screen]">) {
  const { incidentId, screen } = await params;
  if (!(supplementScreens as readonly string[]).includes(screen)) notFound();

  if (!isDemo) return <SupplementConfirm incidentId={incidentId} />;

  if (incidentId !== "125") return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title="보완 요청·재제출" />
    <p>보완 요청 시연은 RF-2026-0125 사건에서 확인할 수 있습니다.</p>
    <div className={styles.actions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink></div>
  </main>;

  return <SupplementWorkflow incidentId={incidentId} screen={screen as SupplementScreen} />;
}
