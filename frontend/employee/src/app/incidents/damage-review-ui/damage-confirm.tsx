"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  confirmTransactions, EmployeeApiError, errorState, getEmployeeIncident, getTransactionReviewData,
  type AvailableTransaction, type IncidentSummary, type TransactionReviewData,
} from "../../employee-service";
import styles from "../../page.module.css";
import { maskAccountNumber } from "../account-number";
import { ActionLink, InfoCard, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import css from "./damage-confirm.module.css";
import { formatOccurredAt, formatWon } from "./damage-transactions";

const statusLabels = { PENDING: "고객이 고른 거래", CONFIRMED: "확정됨", REJECTED: "제외됨" } as const;
const conflictMessage = "다른 곳에서 사건이 바뀌었습니다. 다시 불러왔으니 확인 후 확정해 주세요.";

function statusLabel({ reservedByOtherIncident, reviewStatus }: AvailableTransaction) {
  if (reservedByOtherIncident) return "다른 사건에서 확정";
  return reviewStatus ? statusLabels[reviewStatus] : "";
}

function initiallyChecked(transactions: AvailableTransaction[]) {
  return new Set(transactions
    .filter(({ reviewStatus, reservedByOtherIncident }) => !reservedByOtherIncident && (reviewStatus === "PENDING" || reviewStatus === "CONFIRMED"))
    .map(({ transactionId }) => transactionId));
}

export function DamageConfirm({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const [incident, setIncident] = useState<IncidentSummary>();
  const [review, setReview] = useState<TransactionReviewData>();
  const [checked, setChecked] = useState<Set<number>>(new Set());
  const [reason, setReason] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [message, setMessage] = useState("");
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    Promise.all([getEmployeeIncident(incidentId, controller.signal), getTransactionReviewData(incidentId, controller.signal)])
      .then(([loadedIncident, loadedReview]) => {
        setIncident(loadedIncident);
        setReview(loadedReview);
        setChecked(initiallyChecked(loadedReview.availableTransactions));
      }).catch((error: unknown) => {
        if (controller.signal.aborted) return;
        router.replace(`/incidents/status?state=${errorState(error)}`);
      });
    return () => controller.abort();
  }, [incidentId, router, reloadKey]);

  const back = <ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>;
  if (!incident || !review) return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title="피해 거래 확정" />
    <p role="status">피해 거래를 불러오는 중입니다.</p>
  </main>;

  const { availableTransactions } = review;
  const newlyChecked = availableTransactions.filter(({ transactionId, reviewStatus }) => checked.has(transactionId) && reviewStatus !== "CONFIRMED");
  const newAmount = newlyChecked.reduce((sum, { amount }) => sum + amount, 0);

  function toggle(transactionId: number, on: boolean) {
    setChecked((previous) => {
      const next = new Set(previous);
      if (on) next.add(transactionId); else next.delete(transactionId);
      return next;
    });
  }

  async function confirm() {
    if (!incident) return;
    setSubmitting(true);
    setMessage("");
    try {
      const result = await confirmTransactions(incidentId, {
        transactionIds: newlyChecked.map(({ transactionId }) => transactionId), reason, version: incident.version,
      });
      setReason("");
      setMessage(`피해 거래 ${result.confirmedTransactions.length}건, ${formatWon(result.confirmedDamageAmount)}을 확정했습니다.`);
      setReloadKey((key) => key + 1);
    } catch (error) {
      if (error instanceof EmployeeApiError && error.status === 409) {
        setMessage(conflictMessage);
        setReloadKey((key) => key + 1);
      } else {
        router.replace(`/incidents/status?state=${errorState(error)}`);
      }
    } finally {
      setSubmitting(false);
    }
  }

  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail={<span>{incident.incident.incidentNumber}</span>} title="피해 거래 확정"
      description="사건 고객의 출금 거래에서 피해 거래를 골라 확정합니다." />
    <section className={work.panel}>
      <h2>출금 거래</h2>
      {availableTransactions.length ? <table className={css.list}>
        <thead><tr><th></th><th>일시</th><th>받은 은행</th><th>받은 계좌</th><th>금액</th><th>상태</th></tr></thead>
        <tbody>{availableTransactions.map((transaction) => {
          const locked = transaction.reviewStatus === "CONFIRMED" || transaction.reservedByOtherIncident;
          return <tr key={transaction.transactionId}>
            <td><input type="checkbox" aria-label={`거래 ${transaction.transactionId}`} checked={checked.has(transaction.transactionId)}
              disabled={locked || submitting} onChange={(event) => toggle(transaction.transactionId, event.target.checked)} /></td>
            <td><time dateTime={transaction.occurredAt}>{formatOccurredAt(transaction.occurredAt)}</time></td>
            <td>{transaction.counterpartyBank}</td>
            <td>{maskAccountNumber(transaction.counterpartyAccount)}</td>
            <td>{formatWon(transaction.amount)}</td>
            <td>{statusLabel(transaction)}</td>
          </tr>;
        })}</tbody>
      </table> : <p>표시할 출금 거래가 없습니다.</p>}
      <p className={css.note}>확정한 거래는 확정 취소를 지원하지 않아 체크가 잠깁니다.</p>
      <label className={css.reason}>사유 (선택)
        <textarea rows={3} value={reason} onChange={(event) => setReason(event.target.value)} />
      </label>
      <div className={css.summary} aria-live="polite">
        <InfoCard label="확정 피해액 합계" description={formatWon(review.confirmedDamageAmount + newAmount)} />
        <InfoCard label="확정할 거래" description={`이미 확정 ${review.confirmedTransactions.length}건 + 새로 선택 ${newlyChecked.length}건`} />
      </div>
    </section>
    {message && <p role="status">{message}</p>}
    <div className={styles.actions}>
      {back}
      <button className={styles.primary} type="button" disabled={!newlyChecked.length || submitting} onClick={confirm}>
        {submitting ? "확정하는 중" : "확정"}
      </button>
    </div>
  </main>;
}
