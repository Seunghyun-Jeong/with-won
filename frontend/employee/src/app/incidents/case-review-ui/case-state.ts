"use client";

import { oneTransaction, serializeTransactions, twoTransactions, useConfirmedTransactions } from "../damage-review-ui/damage-transactions";
import { useCompensationReview } from "../compensation-review-ui/review-state";
import { useRefundDecision } from "../refund-review-ui/refund-session";
import { saveReviewValue, useReviewValue } from "../review-ui/review-session";
import { completedCases } from "./completed-cases-data";

const noticeField = "case-review.notice";

export function useCaseOutcome(incidentId: string, one?: boolean) {
  const confirmed = useConfirmedTransactions(incidentId);
  const preferred = confirmed?.length ? confirmed : one === true ? oneTransaction : twoTransactions;
  const primary = useCompensationReview(incidentId, preferred);
  const alternate = useCompensationReview(incidentId, oneTransaction);
  const useAlternate = !confirmed?.length && one === undefined && !primary.result && !!alternate.result;
  const transactions = useAlternate ? oneTransaction : preferred;
  const compensationReview = useAlternate ? alternate : primary;
  const refundDecision = useRefundDecision(incidentId);
  const notice = useReviewValue(incidentId, noticeField);
  const sample = completedCases.find(({ id }) => id === incidentId);
  const comp = compensationReview.result;
  const refund = sample?.refund ?? (refundDecision?.outcome === "submitted" ? "제출 완료" : refundDecision ? "반려" : "진행 중");
  const compensation = sample?.compensation ?? (comp === "paid" ? "지급 완료" : comp === "rejected" ? "반려" : comp === "failed" ? "모의 입금 실패" : "결정 전");
  const ready = incidentId === "125" && !!refundDecision && (comp === "paid" || comp === "rejected");
  const noticeKey = ready ? `${serializeTransactions(transactions)}:${refundDecision.outcome}:${comp}` : "";
  const closed = !!sample || (!!noticeKey && notice === noticeKey);

  return { refund, compensation, closed, count: transactions.length, ready, noticeKey, refundDecision, compensationReview };
}

export function recordCaseNotice(incidentId: string, noticeKey: string) {
  if (noticeKey) saveReviewValue(incidentId, noticeField, noticeKey);
}
