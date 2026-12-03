import { isDemo } from "../../employee-service";
import IncidentList from "../../incident-list";
import { CompletedList } from "../case-review-ui/completed-list";

export default function CompletedPage() {
  return isDemo ? <CompletedList /> : <IncidentList view="completed" />;
}
