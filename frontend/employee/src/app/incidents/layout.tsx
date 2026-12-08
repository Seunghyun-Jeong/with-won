import { EmployeeShell } from "../employee-shell";

export default function IncidentLayout({ children }: LayoutProps<"/incidents">) {
  return <EmployeeShell>{children}</EmployeeShell>;
}
