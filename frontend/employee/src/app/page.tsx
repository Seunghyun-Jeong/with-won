import { Suspense } from "react";
import { EmployeeShell } from "./employee-shell";
import { IncidentDashboard } from "./incidents/dashboard/incident-dashboard";

export default function Home() {
  return <EmployeeShell><Suspense><IncidentDashboard /></Suspense></EmployeeShell>;
}
