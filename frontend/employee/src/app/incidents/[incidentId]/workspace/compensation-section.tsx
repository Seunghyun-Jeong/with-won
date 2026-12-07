"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import {
  calculateCompensation, confirmApplicationForm, conflictMessage, decideApplication, EmployeeApiError, errorState,
  getCompensationCheckItems, saveCompensationReview, type CheckItemLine, type CheckStatus, type CompensationCalculation,
  type IncidentSummary,
} from "../../../employee-service";
import styles from "../../../page.module.css";
import work from "../../workspace.module.css";
import css from "./case-workspace.module.css";

const statusLabels: Record<CheckStatus, string> = { APPLIES: "해당", NOT_APPLIES: "비해당", NEEDS_CHECK: "확인 필요" };
type EditKey = string;
const editKey = (item: CheckItemLine): EditKey => `${item.itemCode}:${item.incidentTransactionId ?? ""}`;

export function CompensationSection({ summary, application, onReload }: {
  summary: IncidentSummary; application?: { applicationId: number; status: string }; onReload: () => void;
}) {
  const router = useRouter();
  const [items, setItems] = useState<CheckItemLine[]>();
  const [edits, setEdits] = useState<Record<EditKey, { employeeResult: CheckStatus; reason: string }>>({});
  const [topReason, setTopReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [formReason, setFormReason] = useState("");
  const [rate, setRate] = useState("30");
  const [calculation, setCalculation] = useState<CompensationCalculation>();
  const [decisionType, setDecisionType] = useState<"APPROVE" | "REJECT">("APPROVE");
  const [decisionReason, setDecisionReason] = useState("");
  const [publicReason, setPublicReason] = useState("");
  const idempotency = useRef<string>(undefined);

  const formVersion = useMemo(() => {
    const formVersions = summary.applicationFormVersions ?? [];
    return formVersions
      .filter((v) => v.applicationId === application?.applicationId)
      .reduce<(typeof formVersions)[number] | undefined>((latest, v) => !latest || v.versionNo > latest.versionNo ? v : latest, undefined);
  }, [summary.applicationFormVersions, application]);

  useEffect(() => {
    if (!application) return;
    const controller = new AbortController();
    getCompensationCheckItems(application.applicationId, controller.signal).then((result) => setItems(result.checkItems))
      .catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        const state = errorState(problem);
        if (state !== "error") router.replace(`/incidents/status?state=${state}`);
        else setMessage("점검 항목을 불러오지 못했습니다.");
      });
    return () => controller.abort();
  }, [application, router]);

  function edit(item: CheckItemLine, patch: Partial<{ employeeResult: CheckStatus; reason: string }>) {
    const key = editKey(item);
    const base = { employeeResult: item.employeeStatus ?? "NEEDS_CHECK" as CheckStatus, reason: "" };
    setEdits((prev) => ({ ...prev, [key]: { ...base, ...prev[key], ...patch } }));
  }

  async function confirmForm() {
    if (!application || !formVersion || busy || !formReason.trim()) return;
    setBusy(true);
    setMessage("");
    try {
      await confirmApplicationForm(application.applicationId, { formVersionId: formVersion.formVersionId, reason: formReason.trim(), version: summary.version });
      setMessage("자율배상 신청서를 확정했습니다.");
      setFormReason("");
      onReload();
    } catch (problem) {
      if (problem instanceof EmployeeApiError && problem.status === 409) { setMessage(conflictMessage); onReload(); }
      else setMessage("신청서를 확정하지 못했습니다.");
    } finally { setBusy(false); }
  }

  async function saveReview(complete: boolean) {
    if (!application || !items || busy || !topReason.trim()) return;
    setBusy(true);
    setMessage("");
    try {
      const body = {
        items: items.map((item) => {
          const edited = edits[editKey(item)];
          return { itemCode: item.itemCode, incidentTransactionId: item.incidentTransactionId, employeeResult: edited?.employeeResult ?? item.employeeStatus ?? "NEEDS_CHECK", reason: edited?.reason ?? "" };
        }),
        complete, reason: topReason.trim(), version: summary.version,
      };
      await saveCompensationReview(application.applicationId, body);
      setMessage(complete ? "예비심사를 완료했습니다." : "점검 결과를 임시 저장했습니다.");
      onReload();
    } catch (problem) {
      if (problem instanceof EmployeeApiError && problem.status === 409) { setMessage(conflictMessage); onReload(); }
      else if (problem instanceof EmployeeApiError && problem.status === 400) setMessage("필수 항목을 모두 입력해 주세요.");
      else setMessage("저장하지 못했습니다.");
    } finally { setBusy(false); }
  }

  async function runCalculation() {
    if (!application || busy) return;
    const parsed = Number(rate);
    if (!Number.isFinite(parsed) || parsed < 0 || parsed > 100) { setMessage("배상비율은 0~100 사이로 입력해 주세요."); return; }
    setBusy(true);
    setMessage("");
    try {
      const result = await calculateCompensation(application.applicationId, { rate: parsed, version: summary.version });
      setCalculation(result);
      setMessage("배상액을 계산했습니다.");
    } catch (problem) {
      if (problem instanceof EmployeeApiError && problem.status === 409) { setMessage(conflictMessage); onReload(); }
      else setMessage("환급 결과가 모두 등록되어야 계산할 수 있습니다.");
    } finally { setBusy(false); }
  }

  async function submitDecision() {
    if (!application || busy || !decisionReason.trim() || !publicReason.trim()) return;
    if (decisionType === "APPROVE" && !calculation) { setMessage("승인하려면 먼저 배상액을 계산해 주세요."); return; }
    setBusy(true);
    setMessage("");
    idempotency.current ??= crypto.randomUUID();
    try {
      await decideApplication(application.applicationId, idempotency.current, {
        decisionType, calculationId: decisionType === "APPROVE" ? calculation!.calculationId : undefined,
        reason: decisionReason.trim(), publicReason: publicReason.trim(), version: summary.version,
      });
      setMessage(decisionType === "APPROVE" ? "자율배상을 승인했습니다." : "자율배상을 반려했습니다.");
      idempotency.current = undefined;
      setDecisionReason(""); setPublicReason("");
      onReload();
    } catch (problem) {
      if (problem instanceof EmployeeApiError && problem.status === 409) { setMessage(conflictMessage); onReload(); }
      else setMessage("결정을 저장하지 못했습니다.");
    } finally { setBusy(false); }
  }

  if (!application) return <p>자율배상 신청이 없는 사건입니다.</p>;

  return <>
    {message && <p role="status">{message}</p>}
    <section className={work.panel}>
      <h2>자율배상 신청서 확정</h2>
      {formVersion ? <>
        <p>제출본 v{formVersion.versionNo} · {formVersion.versionType}</p>
        <label className={css.field}>확정 사유
          <textarea rows={2} value={formReason} onChange={(event) => setFormReason(event.target.value)} /></label>
        <div className={styles.actions}>
          <button className={styles.button} type="button" disabled={busy || !formReason.trim()} onClick={() => void confirmForm()}>신청서 확정</button>
        </div>
      </> : <p>제출된 자율배상 신청서가 없습니다.</p>}
    </section>
    <section className={work.panel}>
      <h2>자율배상 점검 항목</h2>
      {!items ? <p role="status">불러오는 중입니다.</p> : items.length === 0 ? <p>점검 항목이 없습니다.</p> : <table className={css.table}>
        <thead><tr><th>항목</th><th>범위</th><th>AI 제안</th><th>고객 답변</th><th>직원 판단</th><th>사유</th></tr></thead>
        <tbody>{items.map((item) => {
          const key = editKey(item);
          const edited = edits[key];
          const current = edited?.employeeResult ?? item.employeeStatus ?? "NEEDS_CHECK";
          return <tr key={key}>
            <td>{item.name}</td><td>{item.scope === "TX" ? `거래 ${item.incidentTransactionId}` : "사건 전체"}</td>
            <td>{statusLabels[item.suggestedStatus]}</td><td>{item.answer ?? "—"}{item.answerMismatch && " (답과 다름)"}</td>
            <td><select value={current} onChange={(event) => edit(item, { employeeResult: event.target.value as CheckStatus })}>
              {(Object.keys(statusLabels) as CheckStatus[]).map((value) => <option key={value} value={value}>{statusLabels[value]}</option>)}
            </select></td>
            <td><input value={edited?.reason ?? ""} onChange={(event) => edit(item, { reason: event.target.value })} /></td>
          </tr>;
        })}</tbody>
      </table>}
      <label className={css.field}>예비심사 판단 사유
        <textarea rows={2} value={topReason} onChange={(event) => setTopReason(event.target.value)} /></label>
      <div className={styles.actions}>
        <button className={styles.button} type="button" disabled={busy || !topReason.trim()} onClick={() => void saveReview(false)}>임시 저장</button>
        <button className={styles.primary} type="button" disabled={busy || !topReason.trim()} onClick={() => void saveReview(true)}>예비심사 완료</button>
      </div>
    </section>
    <section className={work.panel}>
      <h2>배상액 계산</h2>
      <label className={css.field}>배상비율(%)
        <input type="number" min="0" max="100" value={rate} onChange={(event) => setRate(event.target.value)} /></label>
      <div className={styles.actions}>
        <button className={styles.button} type="button" disabled={busy} onClick={() => void runCalculation()}>배상액 계산</button>
      </div>
      {calculation && <div className={work.infoCard}>
        <strong>산정 배상액 {calculation.compensationAmount.toLocaleString()}원</strong>
        <p>배상 기준 금액 {calculation.baseAmount.toLocaleString()}원 · 배상비율 {calculation.rate}%</p>
        {calculation.accountCalculations.map((account) => <p key={`${account.fraudBankCode}${account.fraudAccountNumber}`}>
          {account.fraudBankCode} {account.fraudAccountNumber} · 대상 {account.targetAmount.toLocaleString()}원 · 차감 환급 {account.allocatedRefund.toLocaleString()}원
        </p>)}
      </div>}
    </section>
    <section className={work.panel}>
      <h2>자율배상 최종 결정</h2>
      <p>신청 상태: {application.status}</p>
      <label className={css.field}>결정 유형
        <select value={decisionType} onChange={(event) => setDecisionType(event.target.value as "APPROVE" | "REJECT")}>
          <option value="APPROVE">승인</option>
          <option value="REJECT">반려</option>
        </select>
      </label>
      <label className={css.field}>판단 사유(내부)
        <textarea rows={2} value={decisionReason} onChange={(event) => setDecisionReason(event.target.value)} /></label>
      <label className={css.field}>고객 공개 사유
        <textarea rows={2} value={publicReason} onChange={(event) => setPublicReason(event.target.value)} /></label>
      <div className={styles.actions}>
        <button className={styles.primary} type="button" disabled={busy || !decisionReason.trim() || !publicReason.trim()} onClick={() => void submitDecision()}>결정 저장</button>
      </div>
    </section>
  </>;
}
