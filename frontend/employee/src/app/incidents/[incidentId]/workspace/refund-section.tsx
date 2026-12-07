"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import {
  conflictMessage, decideApplication, EmployeeApiError, errorState, getTransactionReviewData, saveRefundResults,
  type IncidentSummary, type RefundDecisionType,
} from "../../../employee-service";
import styles from "../../../page.module.css";
import work from "../../workspace.module.css";
import css from "./case-workspace.module.css";

type Account = { fraudBankCode: string; fraudAccountNumber: string };
type Draft = { amount: string; date: string };

function accountKey({ fraudBankCode, fraudAccountNumber }: Account) {
  return `${fraudBankCode}:${fraudAccountNumber}`;
}

export function RefundSection({ incidentId, summary, application, onReload }: {
  incidentId: string; summary: IncidentSummary; application?: { applicationId: number; status: string };
  onReload: () => void;
}) {
  const router = useRouter();
  const [accounts, setAccounts] = useState<Account[]>();
  const [drafts, setDrafts] = useState<Record<string, Draft>>({});
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [decisionType, setDecisionType] = useState<RefundDecisionType>("SUBMIT_TO_FSS");
  const [reason, setReason] = useState("");
  const [publicReason, setPublicReason] = useState("");
  const idempotency = useRef<string>(undefined);

  useEffect(() => {
    const controller = new AbortController();
    getTransactionReviewData(incidentId, controller.signal).then((data) => {
      const unique = new Map<string, Account>();
      for (const t of data.confirmedTransactions) {
        if (!t.counterpartyBank || !t.counterpartyAccount) continue;
        const account = { fraudBankCode: t.counterpartyBank, fraudAccountNumber: t.counterpartyAccount };
        unique.set(accountKey(account), account);
      }
      setAccounts([...unique.values()]);
    }).catch((problem: unknown) => {
      if (controller.signal.aborted) return;
      const state = errorState(problem);
      if (state !== "error") router.replace(`/incidents/status?state=${state}`);
    });
    return () => controller.abort();
  }, [incidentId, router]);

  const registered = new Map(summary.refund?.map((r) => [accountKey(r), r]) ?? []);

  function update(key: string, patch: Partial<Draft>) {
    setDrafts((prev) => ({ ...prev, [key]: { ...(prev[key] ?? { amount: "", date: "" }), ...patch } }));
  }

  async function submitResults() {
    if (!accounts || busy) return;
    const pending = accounts.filter((account) => !registered.has(accountKey(account)));
    const entries = pending.map((account) => {
      const draft = drafts[accountKey(account)];
      return draft && draft.amount.trim() && draft.date ? { ...account, refundAmount: Number(draft.amount), noticeDate: draft.date } : undefined;
    });
    if (entries.some((entry) => !entry)) {
      setMessage("모든 계좌의 환급금과 통지일을 입력해 주세요.");
      return;
    }
    setBusy(true);
    setMessage("");
    try {
      await saveRefundResults(incidentId, { refundResults: entries as NonNullable<(typeof entries)[number]>[], version: summary.version });
      setMessage("환급 결과를 등록했습니다.");
      setDrafts({});
      onReload();
    } catch (problem) {
      if (problem instanceof EmployeeApiError && problem.status === 409) { setMessage(conflictMessage); onReload(); }
      else if (errorState(problem) !== "error") router.replace(`/incidents/status?state=${errorState(problem)}`);
      else setMessage("저장하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setBusy(false);
    }
  }

  async function submitDecision() {
    if (!application || busy || !reason.trim() || !publicReason.trim()) return;
    setBusy(true);
    setMessage("");
    idempotency.current ??= crypto.randomUUID();
    try {
      await decideApplication(application.applicationId, idempotency.current, {
        decisionType, reason: reason.trim(), publicReason: publicReason.trim(), version: summary.version,
      });
      setMessage(decisionType === "SUBMIT_TO_FSS" ? "금감원 제출로 결정했습니다." : "환급을 반려했습니다.");
      idempotency.current = undefined;
      setReason(""); setPublicReason("");
      onReload();
    } catch (problem) {
      if (problem instanceof EmployeeApiError && problem.status === 409) { setMessage(conflictMessage); onReload(); }
      else if (errorState(problem) !== "error") router.replace(`/incidents/status?state=${errorState(problem)}`);
      else setMessage("결정을 저장하지 못했습니다.");
    } finally {
      setBusy(false);
    }
  }

  if (!application) return <p>환급 신청이 없는 사건입니다.</p>;

  return <>
    {message && <p role="status">{message}</p>}
    <section className={work.panel}>
      <h2>계좌별 모의 환급 결과</h2>
      <p>확정된 피해 거래의 사기이용계좌마다 환급금(0원 포함)과 통지일을 등록합니다.</p>
      {!accounts ? <p role="status">불러오는 중입니다.</p> : accounts.length === 0 ? <p>확정된 피해 거래가 없습니다.</p> : <table className={css.table}>
        <thead><tr><th>사기이용계좌</th><th>환급금</th><th>통지일</th><th>상태</th></tr></thead>
        <tbody>{accounts.map((account) => {
          const key = accountKey(account);
          const result = registered.get(key);
          const draft = drafts[key] ?? { amount: "", date: "" };
          return <tr key={key}>
            <th scope="row">{account.fraudBankCode} {account.fraudAccountNumber}</th>
            <td>{result ? `${result.refundAmount.toLocaleString()}원` :
              <input type="number" min="0" step="1" value={draft.amount} onChange={(event) => update(key, { amount: event.target.value })} />}</td>
            <td>{result ? result.noticeDate : <input type="date" value={draft.date} onChange={(event) => update(key, { date: event.target.value })} />}</td>
            <td>{result ? "등록 완료" : "미등록"}</td>
          </tr>;
        })}</tbody>
      </table>}
      <div className={styles.actions}>
        <button className={styles.primary} type="button" disabled={busy || !accounts?.length} onClick={() => void submitResults()}>환급 결과 등록</button>
      </div>
    </section>
    <section className={work.panel}>
      <h2>환급 최종 결정</h2>
      <p>신청 상태: {application.status}</p>
      <label className={css.field}>결정 유형
        <select value={decisionType} onChange={(event) => setDecisionType(event.target.value as RefundDecisionType)}>
          <option value="SUBMIT_TO_FSS">금감원 제출</option>
          <option value="REJECT">반려</option>
        </select>
      </label>
      <label className={css.field}>판단 사유(내부)
        <textarea rows={2} value={reason} onChange={(event) => setReason(event.target.value)} /></label>
      <label className={css.field}>고객 공개 사유
        <textarea rows={2} value={publicReason} onChange={(event) => setPublicReason(event.target.value)} /></label>
      <div className={styles.actions}>
        <button className={styles.primary} type="button" disabled={busy || !reason.trim() || !publicReason.trim()} onClick={() => void submitDecision()}>결정 저장</button>
      </div>
    </section>
  </>;
}
