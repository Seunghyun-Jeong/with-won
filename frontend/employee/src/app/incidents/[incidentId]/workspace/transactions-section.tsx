"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  confirmTransactions, conflictMessage, EmployeeApiError, errorState, getTransactionReviewData,
  type TransactionReviewData,
} from "../../../employee-service";
import styles from "../../../page.module.css";
import work from "../../workspace.module.css";
import css from "./case-workspace.module.css";

function formatWon(amount: number) {
  return `${amount.toLocaleString()}원`;
}

export function TransactionSection({ incidentId, version, onReload }: {
  incidentId: string; version: number; onReload: () => void;
}) {
  const router = useRouter();
  const [data, setData] = useState<TransactionReviewData>();
  const [selected, setSelected] = useState<Set<number>>(new Set());
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    getTransactionReviewData(incidentId, controller.signal).then((result) => {
      setData(result);
      setSelected(new Set(result.availableTransactions.filter((t) => t.reviewStatus === "CONFIRMED").map((t) => t.transactionId)));
    }).catch((problem: unknown) => {
      if (controller.signal.aborted) return;
      const state = errorState(problem);
      if (state !== "error") router.replace(`/incidents/status?state=${state}`);
      else setMessage("거래 정보를 불러오지 못했습니다.");
    });
    return () => controller.abort();
  }, [incidentId, revision, router]);

  function toggle(transactionId: number, reserved: boolean) {
    if (reserved) return;
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(transactionId)) next.delete(transactionId); else next.add(transactionId);
      return next;
    });
  }

  async function submit() {
    if (!reason.trim() || busy) return;
    setBusy(true);
    setMessage("");
    try {
      await confirmTransactions(incidentId, { transactionIds: [...selected], reason: reason.trim(), version });
      setMessage("피해 거래를 확정했습니다.");
      setReason("");
      onReload();
      setRevision((value) => value + 1);
    } catch (problem) {
      if (problem instanceof EmployeeApiError && problem.status === 409) {
        setMessage(conflictMessage);
        onReload();
        setRevision((value) => value + 1);
      } else if (errorState(problem) !== "error") {
        router.replace(`/incidents/status?state=${errorState(problem)}`);
      } else {
        setMessage("저장하지 못했습니다. 잠시 후 다시 시도해 주세요.");
      }
    } finally {
      setBusy(false);
    }
  }

  if (!data) return <p role="status">거래 정보를 불러오는 중입니다.</p>;

  return <>
    {message && <p role="status">{message}</p>}
    <section className={work.panel}>
      <h2>피해 거래 대조</h2>
      <p>신청서·사건사고사실확인원에 적힌 송금과 은행 원장을 대조한 거래 후보입니다. 피해 거래로 확정할 항목을 선택하세요.</p>
      <table className={css.table}>
        <thead><tr><th></th><th>거래</th><th>금액</th><th>거래 시각</th><th>수취 계좌</th><th>상태</th></tr></thead>
        <tbody>{data.availableTransactions.map((t) => <tr key={t.transactionId}>
          <td><input type="checkbox" checked={selected.has(t.transactionId)} disabled={t.reservedByOtherIncident}
            onChange={() => toggle(t.transactionId, t.reservedByOtherIncident)} /></td>
          <td>{t.transactionId}</td><td>{formatWon(t.amount)}</td><td>{t.occurredAt?.replace("T", " ") ?? "—"}</td>
          <td>{t.counterpartyBank ?? "—"} {t.counterpartyAccount ?? ""}</td>
          <td>{t.reservedByOtherIncident ? "다른 사건에 확정됨" : t.reviewStatus === "CONFIRMED" ? "확정" : t.reviewStatus === "REJECTED" ? "제외" : "검토 대기"}</td>
        </tr>)}</tbody>
      </table>
    </section>
    <section className={work.panel}>
      <h2>확정 피해 거래</h2>
      {data.confirmedTransactions.length === 0 ? <p>확정된 거래가 없습니다.</p> : <table className={css.table}>
        <thead><tr><th>거래</th><th>금액</th><th>거래 시각</th><th>수취 계좌</th></tr></thead>
        <tbody>{data.confirmedTransactions.map((t) => <tr key={t.transactionId}>
          <td>{t.transactionId}</td><td>{formatWon(t.amount)}</td><td>{t.occurredAt?.replace("T", " ") ?? "—"}</td>
          <td>{t.counterpartyBank ?? "—"} {t.counterpartyAccount ?? ""}</td>
        </tr>)}</tbody>
      </table>}
      <p><strong>확정 피해액 {formatWon(data.confirmedDamageAmount)}</strong></p>
    </section>
    <section className={work.panel}>
      <h2>거래 확정 저장</h2>
      <label className={css.field}>판단 사유
        <textarea rows={2} value={reason} onChange={(event) => setReason(event.target.value)} placeholder="확정 사유를 입력하세요." /></label>
      <div className={styles.actions}>
        <button className={styles.primary} type="button" disabled={busy || !reason.trim()} onClick={() => void submit()}>피해 거래 확정 · {selected.size}건</button>
      </div>
    </section>
  </>;
}
