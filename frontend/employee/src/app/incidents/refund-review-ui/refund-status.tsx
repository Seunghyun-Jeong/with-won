"use client";

import { Pill } from "../../incident-list";
import { useRefundDecision } from "./refund-session";

export function RefundStatus({ incidentId }: { incidentId: string }) {
  const decision = useRefundDecision(incidentId);
  if (!decision) return <><small>보완 기한 · 12.07</small><Pill value="보완 대기" /></>;
  return <Pill value={decision.outcome === "submitted" ? "제출 완료" : "반려 완료"} />;
}
