import { notFound } from "next/navigation";
import { damageReviewScreens, type DamageReviewScreen } from "../../../../damage-review-routes";
import { isDemo } from "../../../../employee-service";
import styles from "../../../../page.module.css";
import { DamageConfirm } from "../../../damage-review-ui/damage-confirm";
import { DamageReview } from "../../../damage-review-ui/damage-review";
import { ActionLink, WorkspaceTitle } from "../../../workspace";
import work from "../../../workspace.module.css";

export default async function DamageReviewPage({ params, searchParams }: PageProps<"/incidents/[incidentId]/damage-review/[screen]">) {
  const [{ incidentId, screen }, { transactions }] = await Promise.all([params, searchParams]);
  if (!(damageReviewScreens as readonly string[]).includes(screen)) notFound();

  if (!isDemo) return <DamageConfirm incidentId={incidentId} />;

  if (incidentId !== "125") return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title="환급·자율배상 심사" />
    <p>피해 거래 확정 시연은 RF-2026-0125 사건에서 확인할 수 있습니다.</p>
    <div className={styles.actions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink></div>
  </main>;

  const selection = typeof transactions === "string" ? transactions : undefined;
  return <DamageReview key={`${screen}:${selection ?? ""}`} incidentId={incidentId} screen={screen as DamageReviewScreen} selection={selection} />;
}
