"use client";

import { saveReviewValue, useReviewValue } from "../review-ui/review-session";
import type { DamageTransaction } from "./damage-transactions";

type Account = DamageTransaction["account"];
type RefundResult = { amount: number; date: string };
export type RefundResults = Partial<Record<Account, RefundResult>>;

const field = "damage-review.refund-results";

export function useRefundResults(incidentId: string): RefundResults {
  const value = useReviewValue(incidentId, field);
  try {
    return value ? JSON.parse(value) : {};
  } catch {
    return {};
  }
}

export function recordRefundResults(incidentId: string, results: RefundResults) {
  saveReviewValue(incidentId, field, JSON.stringify(results));
}

export function demoRefundResults(transactions: readonly DamageTransaction[], saved: RefundResults): RefundResults {
  return transactions.length > 1 ? { "1234": { amount: 300000, date: "2026-12-07" }, ...saved } : saved;
}
