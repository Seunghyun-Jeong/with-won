"use client";

import type { CompensationStage } from "../../compensation-review-routes";
import { useConfirmedApplication } from "../compensation-application-ui/application-session";
import { oneTransaction, serializeTransactions, twoTransactions, useConfirmedTransactions } from "../damage-review-ui/damage-transactions";
import { demoRefundResults, useRefundResults } from "../damage-review-ui/refund-results";
import { CalculationReview, RefundRegistration } from "./calculation-review";
import { DecisionReview } from "./decision-review";
import { PreliminaryReview } from "./preliminary-review";
import { useCompensationReview } from "./review-state";

export function CompensationReview({ incidentId, stage, one }: { incidentId: string; stage: CompensationStage; one: boolean }) {
  const confirmed = useConfirmedTransactions(incidentId);
  const application = useConfirmedApplication(incidentId);
  const savedRefunds = useRefundResults(incidentId);
  const transactions = confirmed?.length && (confirmed.length === 1) === one ? confirmed : one ? oneTransaction : twoTransactions;
  const review = useCompensationReview(incidentId, transactions);
  const refunds = demoRefundResults(transactions, savedRefunds);
  const common = { incidentId, transactions, refunds };
  const selectionKey = serializeTransactions(transactions);
  const preliminaryComplete = review.preliminary?.complete === true;

  switch (stage) {
    case "preliminary":
      return <PreliminaryReview key={selectionKey} {...common} review={review} />;
    case "refunds":
      return <RefundRegistration {...common} preliminaryComplete={preliminaryComplete} />;
    case "ready":
    case "calculation":
      return <CalculationReview {...common} stage={stage} preliminaryComplete={preliminaryComplete} />;
    default:
      return <DecisionReview key={selectionKey} {...common} stage={stage} review={review} applicationVersion={application?.version} />;
  }
}
