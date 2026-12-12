"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  confirmTransactions, errorState, getTransactionReviewData, type AvailableTransaction, type TransactionReviewData,
} from "../../../employee-service";
import { maskAccountNumber } from "../../account-number";
import { Badge, Message, PageTitle, formatDateTime, shortWon, useMutation, won, type CaseData, type Tone } from "./workspace-shared";
import css from "./case-workspace.module.css";

function stateOf(transaction: AvailableTransaction): { label: string; tone: Tone } {
  if (transaction.reservedByOtherIncident) return { label: "다른 사건에 확정", tone: "red" };
  if (transaction.reviewStatus === "CONFIRMED") return { label: "확정", tone: "green" };
  if (transaction.reviewStatus === "PENDING") return { label: "신청 거래 · 확인 필요", tone: "amber" };
  if (transaction.reviewStatus === "REJECTED") return { label: "제외", tone: "gray" };
  return { label: "신청 외 거래", tone: "gray" };
}

export function TransactionSection({ data }: { data: CaseData }) {
  const { incidentId, summary } = data;
  const router = useRouter();
  const canEdit = summary.permissions.canEdit;
  const [review, setReview] = useState<TransactionReviewData>();
  const [loadError, setLoadError] = useState("");
  const [selected, setSelected] = useState<Set<number>>(new Set());
  const [reason, setReason] = useState("");
  const [revision, setRevision] = useState(0);
  const reloadAll = () => { setRevision((value) => value + 1); data.reload(); };
  const { busy, message, run } = useMutation(reloadAll);

  useEffect(() => {
    const controller = new AbortController();
    getTransactionReviewData(incidentId, controller.signal).then((result) => {
      setReview(result);
      setSelected(new Set(result.confirmedTransactions.map((t) => t.transactionId)));
    }).catch((problem: unknown) => {
      if (controller.signal.aborted) return;
      const state = errorState(problem);
      if (state === "session") router.replace("/incidents/status?state=session");
      else setLoadError("거래 정보를 불러오지 못했습니다.");
    });
    return () => controller.abort();
  }, [incidentId, revision, router]);

  function toggle(transaction: AvailableTransaction) {
    if (transaction.reservedByOtherIncident || !canEdit) return;
    setSelected((previous) => {
      const next = new Set(previous);
      if (next.has(transaction.transactionId)) next.delete(transaction.transactionId); else next.add(transaction.transactionId);
      return next;
    });
  }

  async function submit() {
    const saved = await run(() => confirmTransactions(incidentId, { transactionIds: [...selected], reason: reason.trim(), version: summary.version }),
      `피해 거래 ${selected.size}건을 확정했습니다.`);
    if (saved) {
      setReason("");
      reloadAll();
    }
  }

  const candidates = review?.availableTransactions.filter((t) => t.reviewStatus !== null) ?? [];
  const candidateTotal = candidates.reduce((sum, t) => sum + t.amount, 0);
  const selectedTotal = review?.availableTransactions.filter((t) => selected.has(t.transactionId)).reduce((sum, t) => sum + t.amount, 0) ?? 0;
  const outside = review?.availableTransactions.filter((t) => t.reviewStatus === null && selected.has(t.transactionId)).length ?? 0;

  return <>
    <PageTitle title="피해 거래 대조" description="고객이 신청한 거래와 은행 원장 기록을 비교하고 실제 피해 거래를 확정합니다." />
    <Message message={message} />
    <section className={`${css.card} ${css.transactionCard}`}>
      <h2 className={css.sectionTitle}>피해 거래 대조</h2>
      <div className={css.statGrid}>
        <div className={css.stat}><p>신청 피해액</p><strong>{summary.damageSummary ? shortWon(summary.damageSummary.claimedAmount) : "—"}</strong></div>
        <div className={css.stat}><p>은행 거래 후보 합계</p><strong>{review ? shortWon(candidateTotal) : "—"}</strong></div>
        <div className={css.stat}><p>확정 피해액</p><strong>{review ? shortWon(review.confirmedDamageAmount) : "—"}</strong></div>
      </div>
      {loadError ? <p role="alert">{loadError}</p> : !review ? <p role="status">거래 정보를 불러오는 중입니다.</p> : <>
        <div className={css.transactionScroll} role="region" aria-label="피해 거래 목록" tabIndex={0}>
          <table className={`${css.table} ${css.transactionTable}`}>
            <colgroup><col /><col /><col /><col /><col /></colgroup>
            <thead><tr>
              <th scope="col">선택</th>
              <th scope="col">거래 시각</th>
              <th scope="col">수취 계좌</th>
              <th scope="col">은행 원장 금액</th>
              <th scope="col">대조 결과</th>
            </tr></thead>
            <tbody>{review.availableTransactions.length === 0 ? <tr><td colSpan={5} className={css.empty}>조회된 거래가 없습니다.</td></tr>
              : review.availableTransactions.map((transaction) => {
                const state = stateOf(transaction);
                return <tr key={transaction.transactionId}>
                  <td><input type="checkbox" aria-label={`거래 ${transaction.transactionId} 선택`} checked={selected.has(transaction.transactionId)}
                    disabled={transaction.reservedByOtherIncident || !canEdit} onChange={() => toggle(transaction)} /></td>
                  <td>{formatDateTime(transaction.occurredAt)}</td>
                  <td className={css.transactionAccount}>{[transaction.counterpartyBank, maskAccountNumber(transaction.counterpartyAccount)].filter(Boolean).join(" ") || "—"}</td>
                  <td>{won(transaction.amount)}</td>
                  <td><Badge tone={state.tone}>{state.label}</Badge></td>
                </tr>;
              })}</tbody>
          </table>
        </div>
        <div className={css.infoBox}>
          <strong>ⓘ 대조 결과</strong>
          <p>고객이 신청한 거래 {candidates.length}건(은행 원장 합계 {won(candidateTotal)}) 중 지금 선택한 거래는 {selected.size}건, {won(selectedTotal)}입니다.
            {outside > 0 && ` 신청서에 없는 거래 ${outside}건이 포함되어 있습니다. 신청서는 고치지 않으므로 필요하면 보완 요청을 보내 주세요.`}</p>
        </div>
        {canEdit && <>
          <label className={css.field}>확정 사유
            <textarea rows={2} value={reason} onChange={(event) => setReason(event.target.value)} placeholder="피해 거래로 확정하는 근거를 입력해 주세요." />
          </label>
          <div className={css.actions}>
            <button type="button" className={css.secondary} onClick={data.openSupplement}>보완 요청</button>
            <button type="button" className={css.primary} disabled={busy || !reason.trim()} onClick={() => void submit()}>피해 거래 확정 · {selected.size}건</button>
          </div>
        </>}
      </>}
    </section>
    <p className={css.note}>금액·시각·수취 계좌는 모두 은행 원장 값입니다. 담당 직원은 신청서를 고치지 않고 거래 확정 또는 보완 요청만 합니다.</p>
  </>;
}
