export const refundReviewScreens = [
  "eligibility", "decision", "validation", "confirm", "submitted", "objection", "reject", "reject-confirm", "rejected",
] as const;

export type RefundReviewScreen = typeof refundReviewScreens[number];

export function refundReviewHref(incidentId: string, screen: RefundReviewScreen = "eligibility") {
  return `/incidents/${encodeURIComponent(incidentId)}/refund-review/${screen}`;
}
