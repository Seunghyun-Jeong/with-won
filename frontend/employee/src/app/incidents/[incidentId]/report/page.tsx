import { IncidentReport } from "../../incident-workflow";

export default async function ReportPage({ params }: PageProps<"/incidents/[incidentId]/report">) {
  const { incidentId } = await params;
  return <IncidentReport incidentId={incidentId} />;
}
