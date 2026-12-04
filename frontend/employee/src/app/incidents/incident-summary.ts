"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { errorState, getEmployeeIncident, isDemo, type IncidentSummary } from "../employee-service";

export function useEmployeeIncident(incidentId: string) {
  const [summary, setSummary] = useState<IncidentSummary>();
  const router = useRouter();
  useEffect(() => {
    if (isDemo) return;
    const controller = new AbortController();
    getEmployeeIncident(incidentId, controller.signal).then(setSummary).catch((error: unknown) => {
      if (controller.signal.aborted) return;
      router.replace(`/incidents/status?state=${errorState(error)}`);
    });
    return () => controller.abort();
  }, [incidentId, router]);
  return summary;
}
