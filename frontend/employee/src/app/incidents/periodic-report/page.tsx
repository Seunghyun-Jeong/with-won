import { isDemo } from "../../employee-service";
import { PeriodicReport } from "../case-review-ui/work-reports";
import { WorkUnavailable } from "../case-review-ui/work-unavailable";

export default function PeriodicReportPage() {
  return isDemo ? <PeriodicReport /> : <WorkUnavailable title="정기 업무 보고서 작성" message="이 환경에서는 정기 업무 보고서 시연을 이용할 수 없습니다." />;
}
