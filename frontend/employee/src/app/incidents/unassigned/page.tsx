import { redirect } from "next/navigation";
import { dashboardTabHref } from "../dashboard/dashboard-tabs";

export default function UnassignedPage() {
  redirect(dashboardTabHref("unassigned"));
}
