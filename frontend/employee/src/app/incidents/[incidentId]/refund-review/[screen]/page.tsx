import { notFound } from "next/navigation";
import { isDemo } from "../../../../employee-service";
import styles from "../../../../page.module.css";
import { refundReviewScreens, type RefundReviewScreen } from "../../../../refund-review-routes";
import { RefundConfirm } from "../../../refund-review-ui/refund-confirm";
import { RefundReview } from "../../../refund-review-ui/refund-review";
import { ActionLink, WorkspaceTitle } from "../../../workspace";
import work from "../../../workspace.module.css";

export default async function RefundReviewPage({ params }: PageProps<"/incidents/[incidentId]/refund-review/[screen]">) {
  const { incidentId, screen } = await params;
  if (!(refundReviewScreens as readonly string[]).includes(screen)) notFound();

  if (!isDemo) return <RefundConfirm incidentId={incidentId} />;

  if (incidentId !== "125") return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title="피해구제 심사" />
    <p>피해구제 심사 시연은 RF-2026-0125 사건에서 확인할 수 있습니다.</p>
    <div className={styles.actions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink></div>
  </main>;

  return <RefundReview key={screen} incidentId={incidentId} screen={screen as RefundReviewScreen} />;
}
