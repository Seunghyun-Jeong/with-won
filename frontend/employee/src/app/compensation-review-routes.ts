const screenByStage = {
  preliminary: ["preliminary", "preliminary-one"],
  refunds: ["refund-results", "refund-results-one"],
  ready: ["calculation-ready", "calculation-ready-one"],
  calculation: ["calculation", "calculation-one"],
  decision: ["decision", "decision-one"],
  approve: ["approve", "approve-one"],
  paid: ["deposit-result", "deposit-result-one"],
  reject: ["reject", "reject-one"],
  validation: ["decision-validation", "decision-validation"],
  rejected: ["rejected", "rejected"],
  failed: ["deposit-failed", "deposit-failed"],
} as const;

export type CompensationStage = keyof typeof screenByStage;

export function parseCompensationReviewScreen(screen: string) {
  const stages = Object.keys(screenByStage) as CompensationStage[];
  const stage = stages.find((candidate) => screenByStage[candidate].some((slug) => slug === screen));
  return stage && { stage, one: screen.endsWith("-one") };
}

export function compensationReviewHref(incidentId: string, stage: CompensationStage = "preliminary", count = 2) {
  const screen = screenByStage[stage][count === 1 ? 1 : 0];
  const path = `/incidents/${encodeURIComponent(incidentId)}/compensation-review/${screen}`;
  return count === 1 && screenByStage[stage][0] === screen ? `${path}?count=1` : path;
}
