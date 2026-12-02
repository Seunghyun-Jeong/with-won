import { notFound } from "next/navigation";
import { parseCompensationReviewScreen } from "../../../../compensation-review-routes";
import { isDemo } from "../../../../employee-service";
import styles from "../../../../page.module.css";
import { CompensationReview } from "../../../compensation-review-ui/compensation-review";
import { ActionLink, WorkspaceTitle } from "../../../workspace";
import work from "../../../workspace.module.css";

export default async function CompensationReviewPage({ params, searchParams }: PageProps<"/incidents/[incidentId]/compensation-review/[screen]">) {
  const { incidentId, screen } = await params;
  const page = parseCompensationReviewScreen(screen);
  if (!page) notFound();

  if (!isDemo || incidentId !== "125") return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title="자율배상 심사" />
    <p>{isDemo ? "자율배상 심사는 RF-2026-0125 시연 사건에서 확인할 수 있습니다." : "이 환경에서는 자율배상 심사 기능을 이용할 수 없습니다."}</p>
    <div className={styles.actions}><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink></div>
  </main>;

  const { count } = await searchParams;
  return <CompensationReview key={`${screen}:${count}`} incidentId={incidentId} stage={page.stage} one={page.one || count === "1"} />;
}
