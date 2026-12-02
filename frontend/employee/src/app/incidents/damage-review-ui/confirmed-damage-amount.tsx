"use client";

import { damageTotal, formatWon, twoTransactions, useConfirmedTransactions } from "./damage-transactions";

export function ConfirmedDamageAmount({ incidentId }: { incidentId: string }) {
  const transactions = useConfirmedTransactions(incidentId) ?? twoTransactions;
  return <><strong>{formatWon(damageTotal(transactions))}</strong><small>확정 {transactions.length}건</small></>;
}
