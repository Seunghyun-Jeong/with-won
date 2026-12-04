"use client";

import { damageReviewHref, type DamageReviewScreen } from "../../damage-review-routes";
import { useReviewValue } from "../review-ui/review-session";

export const damageTransactions = [
  { id: "TR-001", time: "11:31", account: "1234", accountLabel: "A", amount: 1800000, refund: 300000 },
  { id: "TR-002", time: "11:47", account: "5678", accountLabel: "B", amount: 600000, refund: 0 },
  { id: "TR-003", time: "11:52", account: "9012", accountLabel: "C", amount: 250000, refund: null },
] as const;

export type DamageTransaction = typeof damageTransactions[number];
export const oneTransaction = damageTransactions.slice(0, 1);
export const twoTransactions = damageTransactions.slice(0, 2);
export const confirmedTransactionsField = "damage-review.confirmed";

const won = new Intl.NumberFormat("ko-KR");

export function formatWon(amount: number) {
  return `${won.format(amount)}원`;
}

// 서버의 ISO 일시("2026-01-02T11:31:00")를 "2026.01.02 11:31"로 표시한다.
export function formatOccurredAt(occurredAt: string) {
  return occurredAt.slice(0, 16).replace("T", " ").replaceAll("-", ".");
}

export function damageTotal(transactions: readonly DamageTransaction[]) {
  return transactions.reduce((sum, transaction) => sum + transaction.amount, 0);
}

export function parseTransactions(value: string) {
  const ids = new Set(value.split(","));
  return damageTransactions.filter(({ id }) => ids.has(id));
}

export function serializeTransactions(transactions: readonly DamageTransaction[]) {
  return transactions.map(({ id }) => id).join(",");
}

export function useConfirmedTransactions(incidentId: string) {
  const value = useReviewValue(incidentId, confirmedTransactionsField);
  return value ? parseTransactions(value) : undefined;
}

export function transactionSelectionHref(incidentId: string, screen: DamageReviewScreen, transactions: readonly DamageTransaction[]) {
  const href = damageReviewHref(incidentId, screen);
  const preset = screen === "select" || screen === "confirm" ? twoTransactions : oneTransaction;
  const ordered = damageTransactions.filter((transaction) => transactions.includes(transaction));
  const selection = serializeTransactions(ordered);
  return selection === serializeTransactions(preset) ? href : `${href}?${new URLSearchParams({ transactions: selection })}`;
}
