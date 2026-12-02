"use client";

import { serializeTransactions, type DamageTransaction } from "../damage-review-ui/damage-transactions";
import { saveReviewValue, useReviewValue } from "../review-ui/review-session";

export type Preliminary = {
  exclusion: string;
  duplicate: string;
  reason: string;
  checked: string[];
  complete?: boolean;
};

export type Decision = {
  reason: string;
  evidence: string[];
  outcome: "approve" | "reject";
};

type Review = {
  preliminary?: Preliminary;
  decision?: Decision;
  result?: "paid" | "failed" | "rejected";
};

function reviewField(transactions: readonly DamageTransaction[]) {
  return `compensation-review.${serializeTransactions(transactions)}`;
}

export function useCompensationReview(incidentId: string, transactions: readonly DamageTransaction[]): Review {
  const value = useReviewValue(incidentId, reviewField(transactions));
  try {
    return value ? JSON.parse(value) ?? {} : {};
  } catch {
    return {};
  }
}

export function saveCompensationReview(incidentId: string, transactions: readonly DamageTransaction[], review: Review) {
  saveReviewValue(incidentId, reviewField(transactions), JSON.stringify(review));
}

export type CompensationReviewState = Review;
