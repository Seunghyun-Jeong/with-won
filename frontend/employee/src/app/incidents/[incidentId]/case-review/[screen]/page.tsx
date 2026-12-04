import { notFound, redirect } from "next/navigation";
import { caseReviewScreens, completedAccessRequestHref, type CaseReviewScreen } from "../../../../case-review-routes";
import { isDemo } from "../../../../employee-service";
import { supplementHref } from "../../../../supplement-routes";
import { CaseHistory, CaseOutcome, SupplementHistory } from "../../../case-review-ui/case-outcome";
import { CaseHistoryConfirm, CaseOutcomeConfirm } from "../../../case-review-ui/case-result-confirm";
import { completedCases } from "../../../case-review-ui/completed-cases-data";
import { ReportEditConfirm, ReportVersionsConfirm } from "../../../case-review-ui/report-confirm";
import { ReportEditor, ReportVersions } from "../../../case-review-ui/report-editor";
import { WorkUnavailable } from "../../../case-review-ui/work-unavailable";
import { IncidentDetail } from "../../incident-detail";

export default async function CaseReviewPage({ params, searchParams }: PageProps<"/incidents/[incidentId]/case-review/[screen]">) {
  const [{ incidentId, screen }, { count }] = await Promise.all([params, searchParams]);
  if (!caseReviewScreens.some((value) => value === screen)) notFound();
  if (!isDemo) {
    switch (screen as CaseReviewScreen) {
      case "outcome":
        return <CaseOutcomeConfirm incidentId={incidentId} />;
      case "history":
        return <CaseHistoryConfirm incidentId={incidentId} />;
      case "supplements":
        redirect(supplementHref(incidentId, "history"));
      case "report":
        return <IncidentDetail incidentId={incidentId} reviewBackground reportVersions={<ReportVersionsConfirm incidentId={incidentId} />} />;
      case "report-edit":
        return <ReportEditConfirm incidentId={incidentId} />;
    }
  }
  const sample = completedCases.find(({ id }) => id === incidentId);
  if (incidentId !== "125" && !sample) {
    return <WorkUnavailable title="결과 통지·종결" message="이 화면은 RF-2026-0125 및 처리 완료 시연 사건에서 확인할 수 있습니다." />;
  }
  if (sample && !sample.canViewReport) {
    redirect(completedAccessRequestHref(incidentId));
  }

  const one = count === "1" ? true : undefined;
  switch (screen as CaseReviewScreen) {
    case "outcome":
      return <CaseOutcome incidentId={incidentId} one={one} />;
    case "history":
      return <CaseHistory incidentId={incidentId} one={one} />;
    case "supplements":
      return <SupplementHistory incidentId={incidentId} one={one} />;
    case "report":
      return <IncidentDetail incidentId={incidentId} reviewBackground reportVersions={<ReportVersions incidentId={incidentId} />} />;
    case "report-edit":
      return <ReportEditor incidentId={incidentId} />;
  }
}
