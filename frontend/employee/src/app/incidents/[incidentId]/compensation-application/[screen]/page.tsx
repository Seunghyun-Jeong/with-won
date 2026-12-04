import { notFound } from "next/navigation";
import { compensationApplicationScreens, type CompensationApplicationScreen } from "../../../../compensation-application-routes";
import { isDemo } from "../../../../employee-service";
import styles from "../../../../page.module.css";
import { CompensationApplicationConfirm } from "../../../compensation-application-ui/compensation-application-confirm";
import { CompensationApplication } from "../../../compensation-application-ui/compensation-application";
import { ActionLink, WorkspaceTitle } from "../../../workspace";
import work from "../../../workspace.module.css";

export default async function CompensationApplicationPage({ params }: PageProps<"/incidents/[incidentId]/compensation-application/[screen]">) {
  const { incidentId, screen } = await params;
  if (!(compensationApplicationScreens as readonly string[]).includes(screen)) notFound();

  if (!isDemo) return <CompensationApplicationConfirm incidentId={incidentId} />;

  if (incidentId !== "125") return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title="자율배상 신청서 검토·확정" />
    <p>신청서 확정 시연은 RF-2026-0125 사건에서 확인할 수 있습니다.</p>
    <div className={styles.actions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink></div>
  </main>;

  return <CompensationApplication incidentId={incidentId} screen={screen as CompensationApplicationScreen} />;
}
