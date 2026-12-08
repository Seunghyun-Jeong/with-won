import { notFound, redirect } from "next/navigation";
import { analysisScreens, compactScreens, demoOriginalScreens, dialogScreens, type AnalysisScreen, type CompactScreen, type DialogScreen } from "../../../../analysis-routes";
import { isDemo } from "../../../../employee-service";
import styles from "../../../../page.module.css";
import { IncidentDetail } from "../../incident-detail";
import { CompactReview } from "../../../review-ui/compact-review";
import { ReviewDialog } from "../../../review-ui/review-dialogs";
import { AnalysisOverview } from "../../../review-ui/overview";
import { ApprovalReview, SimilarCases } from "../../../review-ui/approval";
import { Reanalysis } from "../../../review-ui/reanalysis";
import { LiveAnalysis } from "../../../review-ui/live-analysis";
import { LiveApproval } from "../../../review-ui/live-approval";
import { LiveReanalysis } from "../../../review-ui/live-reanalysis";
import { LiveSimilarCases } from "../../../review-ui/live-similar";
import { LiveClassification, LiveDiscrepancy } from "../../../review-ui/live-review-actions";
import { ActionLink, WorkspaceTitle } from "../../../workspace";
import work from "../../../workspace.module.css";

const timelineScreens: AnalysisScreen[] = ["timeline", "timeline-confirm", "timeline-add", "timeline-added", "timeline-remove", "timeline-removed"];
const classificationScreens: AnalysisScreen[] = ["classification", "classification-type", "classification-confirm"];
const discrepancyScreens: AnalysisScreen[] = ["discrepancy", "discrepancy-plain"];

export default async function EmployeeAnalysisPage({ params, searchParams }: PageProps<"/incidents/[incidentId]/analysis/[screen]">) {
  const { incidentId, screen: slug } = await params;
  if (!Object.hasOwn(analysisScreens, slug)) notFound();
  const screen = slug as AnalysisScreen;
  if (!isDemo && demoOriginalScreens.includes(screen)) redirect(`/incidents/${encodeURIComponent(incidentId)}#evidence`);
  // 실제 모드의 메모 읽기와 저장은 사건 상세 한 곳(LiveCaseNotes)에만 둔다.
  if (!isDemo && screen === "memo") redirect(`/incidents/${encodeURIComponent(incidentId)}#case-records`);
  if (!isDemo && screen === "reanalysis") return <LiveReanalysis incidentId={incidentId} />;
  if (!isDemo && screen === "approval") return <LiveApproval incidentId={incidentId} />;
  if (!isDemo && screen === "similar") return <LiveSimilarCases incidentId={incidentId} />;
  if (!isDemo && timelineScreens.includes(screen)) redirect(`/incidents/${encodeURIComponent(incidentId)}#analysis-timeline`);
  if (!isDemo && classificationScreens.includes(screen)) return <LiveClassification incidentId={incidentId} />;
  if (!isDemo && discrepancyScreens.includes(screen)) return <LiveDiscrepancy incidentId={incidentId} />;
  if (!isDemo) return <LiveAnalysis incidentId={incidentId} screen={screen} />;
  if (incidentId !== "125") return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail="AI 검토" title={analysisScreens[screen].title}>
      <ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>
    </WorkspaceTitle>
    <p>현재 사건의 이 화면에 표시할 검토 자료가 없습니다.</p>
  </main>;
  if (screen === "overview") return <AnalysisOverview incidentId={incidentId} />;
  if (screen === "approval") return <ApprovalReview incidentId={incidentId} />;
  if (screen === "similar") return <SimilarCases incidentId={incidentId} />;
  if (screen === "reanalysis") return <Reanalysis incidentId={incidentId} />;
  if ((compactScreens as readonly string[]).includes(screen)) return <CompactReview incidentId={incidentId} screen={screen as CompactScreen} />;
  if (!(dialogScreens as readonly string[]).includes(screen)) notFound();
  const { from } = await searchParams;
  const previous = from === "overview" || from === "approval" || from === "reanalysis" || from === "timeline" ? from : undefined;
  return <>
    <IncidentDetail incidentId={incidentId} reviewBackground />
    <ReviewDialog incidentId={incidentId} screen={screen as DialogScreen} from={previous} />
  </>;
}
