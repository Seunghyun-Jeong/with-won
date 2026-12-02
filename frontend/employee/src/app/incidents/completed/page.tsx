import { isDemo } from "../../employee-service";
import { CompletedList } from "../case-review-ui/completed-list";
import { WorkUnavailable } from "../case-review-ui/work-unavailable";

export default function CompletedPage() {
  return isDemo ? <CompletedList /> : <WorkUnavailable title="처리 완료 사건 조회" message="이 환경에서는 처리 완료 사건 시연을 이용할 수 없습니다." />;
}
