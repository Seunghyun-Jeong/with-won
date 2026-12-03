export const completedCasesHref = "/incidents/completed";
export const dailyWorkHref = "/incidents/daily";
export const periodicReportHref = "/incidents/periodic-report";
export const caseReviewScreens = ["outcome", "report", "report-edit", "history", "supplements"] as const;
export type CaseReviewScreen = typeof caseReviewScreens[number];

export function completedAccessRequestHref(incidentId: string) {
  return `/incidents/${encodeURIComponent(incidentId)}/access-request?from=completed`;
}

export function caseReviewHref(incidentId: string, screen: CaseReviewScreen = "outcome", count?: number) {
  const path = `/incidents/${encodeURIComponent(incidentId)}/case-review/${screen}`;
  return count === 1 ? `${path}?count=1` : path;
}
