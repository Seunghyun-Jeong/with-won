import { notFound } from "next/navigation";
import { caseReviewScreens, completedCasesHref, type CaseReviewScreen } from "../../../../case-review-routes";
import { isDemo } from "../../../../employee-service";
import { CaseHistory, CaseOutcome, SupplementHistory } from "../../../case-review-ui/case-outcome";
import { completedCases } from "../../../case-review-ui/completed-cases-data";
import { ReportEditor, ReportVersions } from "../../../case-review-ui/report-editor";
import { WorkUnavailable } from "../../../case-review-ui/work-unavailable";
import { IncidentDetail } from "../../incident-detail";

export default async function CaseReviewPage({ params, searchParams }: PageProps<"/incidents/[incidentId]/case-review/[screen]">) {
  const [{ incidentId, screen }, { count }] = await Promise.all([params, searchParams]);
  if (!caseReviewScreens.some((value) => value === screen)) notFound();
  const sample = completedCases.find(({ id }) => id === incidentId);
  if (!isDemo || (incidentId !== "125" && !sample)) {
    return <WorkUnavailable title="결과 통지·종결" message={isDemo ? "이 화면은 RF-2026-0125 및 처리 완료 시연 사건에서 확인할 수 있습니다." : "이 환경에서는 결과 통지·종결 시연을 이용할 수 없습니다."} />;
  }
  if (sample && !sample.canViewReport) {
    return <WorkUnavailable title="열람 제한" message="이 완료 사건의 보고서와 처리 이력을 열람할 권한이 없습니다." href={completedCasesHref} back="처리 완료 목록" />;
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
      return <>
        <IncidentDetail incidentId={incidentId} reviewBackground reportVersions={<ReportVersions incidentId={incidentId} />} />
        <ReportEditor incidentId={incidentId} />
      </>;
  }
}
