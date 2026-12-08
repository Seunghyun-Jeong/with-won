import { EmployeeShell } from "../employee-shell";

export default function SupportLayout({ children }: LayoutProps<"/support">) {
  return <EmployeeShell>{children}</EmployeeShell>;
}
