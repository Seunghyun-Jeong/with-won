"use client";

import { saveReviewValue, useReviewValue } from "../review-ui/review-session";

export type Evidence = "application" | "transactions";
export type RefundDraft = { reason: string; evidence: Evidence[]; transactionIds?: string[] };
export type RefundDecision = RefundDraft & { outcome: "submitted" | "rejected"; transactionIds: string[] };

function useRefundValue<T>(incidentId: string, field: string): T | undefined {
  const value = useReviewValue(incidentId, `refund-review.${field}`);
  try {
    return value ? JSON.parse(value) : undefined;
  } catch {
    return undefined;
  }
}

export function useRefundDraft(incidentId: string, kind: "decision" | "reject") {
  return useRefundValue<RefundDraft>(incidentId, kind);
}

export function useRefundDecision(incidentId: string) {
  return useRefundValue<RefundDecision>(incidentId, "outcome");
}

export function saveRefundDraft(incidentId: string, kind: "decision" | "reject", draft: RefundDraft) {
  saveReviewValue(incidentId, `refund-review.${kind}`, JSON.stringify(draft));
}

export function saveRefundDecision(incidentId: string, decision: RefundDecision) {
  saveReviewValue(incidentId, "refund-review.outcome", JSON.stringify(decision));
}
