import { isDemo } from "../../employee-service";
import { DailyWork } from "../case-review-ui/work-reports";
import { WorkUnavailable } from "../case-review-ui/work-unavailable";

export default function DailyPage() {
  return isDemo ? <DailyWork /> : <WorkUnavailable title="일일 업무 현황" message="이 환경에서는 일일 업무 현황 시연을 이용할 수 없습니다." />;
}
