import { EmployeeShell } from "./employee-shell";
import IncidentList from "./incident-list";

export default function Home() {
  return <EmployeeShell><IncidentList view="all" /></EmployeeShell>;
}
