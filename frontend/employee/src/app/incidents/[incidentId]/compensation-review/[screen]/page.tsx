import { notFound } from "next/navigation";
import { parseCompensationReviewScreen } from "../../../../compensation-review-routes";
import { isDemo } from "../../../../employee-service";
import styles from "../../../../page.module.css";
import { CompensationConfirm } from "../../../compensation-review-ui/compensation-confirm";
import { CompensationReview } from "../../../compensation-review-ui/compensation-review";
import { ActionLink, WorkspaceTitle } from "../../../workspace";
import work from "../../../workspace.module.css";

export default async function CompensationReviewPage({ params, searchParams }: PageProps<"/incidents/[incidentId]/compensation-review/[screen]">) {
  const { incidentId, screen } = await params;
  const page = parseCompensationReviewScreen(screen);
  if (!page) notFound();

  if (!isDemo) return <CompensationConfirm incidentId={incidentId} />;

  if (incidentId !== "125") return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title="자율배상 심사" />
    <p>자율배상 심사는 RF-2026-0125 시연 사건에서 확인할 수 있습니다.</p>
    <div className={styles.actions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink></div>
  </main>;

  const { count } = await searchParams;
  return <CompensationReview key={`${screen}:${count}`} incidentId={incidentId} stage={page.stage} one={page.one || count === "1"} />;
}
