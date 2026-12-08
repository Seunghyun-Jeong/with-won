import { notFound, redirect } from "next/navigation";
import { CaseWorkspace } from "./workspace/case-workspace";

export default async function IncidentPage({ params }: PageProps<"/incidents/[incidentId]">) {
  const { incidentId } = await params;
  if (incidentId === "RF-2026-0125") redirect("/incidents/125");
  if (!/^\d+$/.test(incidentId)) notFound();
  return <CaseWorkspace incidentId={incidentId} />;
}
