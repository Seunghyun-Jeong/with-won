"use client";

import Image from "next/image";
import Link from "next/link";
import { useState, type FormEvent, type ReactNode } from "react";
import { compensationApplicationHref } from "../../compensation-application-routes";
import { caseReviewHref } from "../../case-review-routes";
import { compensationReviewHref } from "../../compensation-review-routes";
import styles from "../../page.module.css";
import { refundReviewHref } from "../../refund-review-routes";
import { supplementHref } from "../../supplement-routes";
import { WorkspaceTitle } from "../workspace";
import { useConfirmedApplication } from "../compensation-application-ui/application-session";
import { useCompensationReview } from "../compensation-review-ui/review-state";
import { useRefundDecision } from "../refund-review-ui/refund-session";
import { damageTotal, damageTransactions, formatWon, transactionSelectionHref, twoTransactions, type DamageTransaction } from "./damage-transactions";
import { demoRefundResults, recordRefundResults, type RefundResults } from "./refund-results";
import css from "./damage-review.module.css";

type BadgeTone = "green" | "amber" | "blue" | "neutral";
type Account = DamageTransaction["account"];
type RefundDraft = { amount: string; date: string };
const emptyDraft: RefundDraft = { amount: "", date: "" };
const linkClass = `${styles.button} ${css.overviewButton}`;
const primaryClass = `${styles.primary} ${css.overviewButton}`;
const softClass = `${styles.soft} ${css.overviewButton}`;

function Badge({ tone, children }: { tone: BadgeTone; children: ReactNode }) {
  return <span className={css.badge} data-tone={tone}>{children}</span>;
}

function RefundTable({ incidentId, transactions, saved }: {
  incidentId: string; transactions: DamageTransaction[]; saved: RefundResults;
}) {
  const [drafts, setDrafts] = useState<Partial<Record<Account, RefundDraft>>>({});
  const results = demoRefundResults(transactions, saved);
  const pending = transactions.filter(({ account }) => !results[account]);
  const ready = pending.length > 0 && pending.every(({ account }) => {
    const draft = drafts[account];
    return draft?.amount.trim() && draft.date && Number.isSafeInteger(Number(draft.amount)) && Number(draft.amount) >= 0;
  });

  function update(account: Account, name: keyof RefundDraft, value: string) {
    setDrafts((previous) => ({ ...previous, [account]: { ...(previous[account] ?? emptyDraft), [name]: value } }));
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!ready) return;
    const next = { ...saved };
    for (const { account } of pending) {
      const draft = drafts[account]!;
      next[account] = { amount: Number(draft.amount), date: draft.date };
    }
    recordRefundResults(incidentId, next);
    setDrafts({});
  }

  return <section className={`${css.card} ${css.refunds}`}>
    <header className={css.cardHeader}><h2>계좌별 모의 환급 결과</h2>
      <Badge tone="neutral">{transactions.length - pending.length} / {transactions.length} 등록</Badge>
    </header>
    <p>상대 계좌별 통지 결과를 입력합니다. 환급금 0원도 등록합니다.</p>
    <form onSubmit={submit}>
      <table className={`${css.table} ${css.refundTable}`}>
        <colgroup><col /><col /><col /><col /></colgroup>
        <thead><tr><th scope="col">사기 계좌</th><th scope="col">환급금</th><th scope="col">통지일</th><th scope="col">상태</th></tr></thead>
        <tbody>{transactions.map(({ account, accountLabel }) => {
          const result = results[account];
          const draft = drafts[account] ?? emptyDraft;
          return <tr key={account} data-pending={!result || undefined}>
            <th scope="row">{accountLabel} · 끝 {account}</th>
            <td>{result ? formatWon(result.amount) : <input type="number" min="0" step="1" inputMode="numeric" required
              aria-label={`계좌 ${accountLabel} 환급금`} placeholder="금액 입력" value={draft.amount} onChange={(event) => update(account, "amount", event.target.value)} />}</td>
            <td>{result ? result.date.replaceAll("-", ".") : <span className={css.dateInput} data-empty={!draft.date || undefined}>
              {!draft.date && <span aria-hidden="true">날짜 선택</span>}
              <input type="date" required aria-label={`계좌 ${accountLabel} 통지일`} value={draft.date} onChange={(event) => update(account, "date", event.target.value)} />
            </span>}</td>
            <td><Badge tone={result ? "green" : "amber"}>{result ? "등록" : "미등록"}</Badge></td>
          </tr>;
        })}</tbody>
      </table>
      <footer className={css.refundFooter}>
        <div aria-live="polite"><strong>{pending.length ? "남은 작업" : "등록 완료"}</strong>
          <p>{pending.length ? `계좌 ${pending.map(({ accountLabel }) => accountLabel).join("·")}의 환급액과 통지일을 입력해 주세요.` : "선택한 거래의 계좌별 환급 결과가 등록됐습니다."}</p>
        </div>
        <button className={primaryClass} type="submit" disabled={!ready}>환급 결과 등록</button>
      </footer>
    </form>
  </section>;
}

export function DamageOverview({ incidentId, confirmed, refunds }: {
  incidentId: string; confirmed?: DamageTransaction[]; refunds: RefundResults;
}) {
  const selected = confirmed ?? twoTransactions;
  const compensation = useCompensationReview(incidentId, selected);
  const refundDecision = useRefundDecision(incidentId);
  const application = useConfirmedApplication(incidentId);
  const detail = `/incidents/${encodeURIComponent(incidentId)}`;
  const count = selected.length;
  const results = demoRefundResults(selected, refunds);
  const missingResults = selected.some(({ account }) => !results[account]);
  const preliminaryComplete = compensation.preliminary?.complete;
  const prelim = compensationReviewHref(incidentId, "preliminary", count);
  const accountResultsHref = compensationReviewHref(incidentId, preliminaryComplete && !missingResults ? "ready" : "refunds", count);
  const nextDecision = compensationReviewHref(incidentId, compensation.result ?? (preliminaryComplete && !missingResults ? "calculation" : "preliminary"), count);
  const compensationStatus = compensation.result === "paid" ? "모의 입금 완료" : compensation.result === "rejected" ? "반려 완료" :
    compensation.result === "failed" ? "모의 입금 실패" : preliminaryComplete && !missingResults ? "계산 가능" : "승인 조건 미충족";
  const confirmedBadge = confirmed ? "확정 완료" : "검토 필요";
  const selectionHref = transactionSelectionHref(incidentId, count === 1 ? "select-one" : "select", selected);
  const confirmationHref = transactionSelectionHref(incidentId, count === 1 ? "confirm-one" : "confirm", selected);

  return <main className={`${styles.main} ${css.overview}`}>
    <WorkspaceTitle title="환급·자율배상 심사 종합" description="거래와 증빙을 확인하고 환급과 자율배상의 결과를 절차별로 기록합니다.">
      <div className={css.overviewActions}>
        <Link className={`${linkClass} ${css.refundReviewLink}`} href={refundReviewHref(incidentId)}>
          피해구제 심사<Image src="/figma/damage-review/refund-arrow.svg" alt="" width={18} height={18} />
        </Link>
        <Link className={linkClass} href={caseReviewHref(incidentId, "report")}>통합 보고서</Link>
        <Link className={linkClass} href={supplementHref(incidentId)}>보완 요청</Link>
      </div>
    </WorkspaceTitle>
    <section className={`${css.card} ${css.caseMeta}`} aria-label="사건 기본 정보">
      <div><span>사건번호</span><div><strong>RF-2026-0125</strong><Badge tone="green">내 담당 사건</Badge></div></div>
      <div><span>신청 절차</span><strong>환급 및 자율배상</strong></div>
      <div><span>피해금액</span><strong>{formatWon(damageTotal(selected))}</strong></div>
      <div><span>확정 대상</span><strong>{count}건</strong></div>
    </section>
    <section className={`${css.card} ${css.progress}`} aria-label="심사 진행">
      <div><strong>피해 거래 확정</strong><Badge tone={confirmed ? "green" : "amber"}>{confirmedBadge}</Badge></div>
      <div><strong>신청서·예비심사</strong><Badge tone="blue">{preliminaryComplete ? "예비심사 완료" : "진행 중"}</Badge></div>
      <div><strong>절차별 최종 결정</strong><Badge tone="neutral">{compensation.result ? "자율배상 결정 완료" : "확정 전"}</Badge></div>
    </section>
    <div className={css.overviewColumns}>
      <div>
        <section className={`${css.card} ${css.transactions}`}>
          <header className={css.cardHeader}><h2>피해 거래 확정</h2><Link className={linkClass} href={`${detail}#transactions`}>거래 근거 보기</Link></header>
          <table className={`${css.table} ${css.damageTable}`}>
            <colgroup><col /><col /><col /></colgroup>
            <thead><tr><th scope="col">거래</th><th scope="col">신청 금액</th><th scope="col">확인 상태</th></tr></thead>
            <tbody>{damageTransactions.map((transaction) => {
              const included = selected.includes(transaction);
              const attention = included && transaction.id === "TR-002" && !confirmed;
              return <tr key={transaction.id} data-attention={attention || undefined}>
                <th scope="row">{transaction.id}</th><td>{formatWon(transaction.amount)}</td>
                <td><Badge tone={attention ? "amber" : "green"}>{included ? "일치" : "확정 제외"}</Badge></td>
              </tr>;
            })}</tbody>
          </table>
          <footer className={css.transactionFooter}>
            <p>{selected.map(({ id }) => id).join("·")} · 확정 대상 {count}건</p>
            <div><Link className={linkClass} href={selectionHref}>거래 직접 선택</Link>
              <Link className={primaryClass} href={confirmationHref}>거래 확정 · {count}건</Link></div>
          </footer>
        </section>
        <RefundTable incidentId={incidentId} transactions={selected} saved={refunds} />
      </div>
      <div>
        <section className={`${css.card} ${css.compensation}`}>
          <h2>자율배상 심사</h2>
          <div className={css.compensationRow}><div><strong>자율배상 신청서</strong><p>{application ? `직원 확정본 v${application.version} · 예비심사 대상` : "고객 제출본 확인 · 최종 결정과 별개"}</p></div>
            <Link className={linkClass} href={compensationApplicationHref(incidentId, application ? "versions" : "review")}>{application ? "신청서 확정본 보기" : "신청서 검토·확정"}</Link></div>
          <div className={css.compensationRow}><div><strong>예비심사</strong><p>사건·거래별 적용 제외 및 과실 항목</p></div>
            <Link className={softClass} href={prelim}>점검표 열기</Link></div>
          <div className={css.compensationRow}><div><strong>배상액 계산</strong><p>{missingResults ? "계좌별 환급 결과 등록이 필요합니다." : preliminaryComplete ? "배상액을 계산할 수 있습니다." : "예비심사 확정이 필요합니다."}</p></div>
            <Link className={linkClass} href={accountResultsHref}>계산 조건 확인</Link></div>
          <p className={css.compensationNote}>예비심사와 계좌별 환급 결과가 확정되면 계산할 수 있습니다.</p>
        </section>
        <section className={`${css.card} ${css.decisions}`}>
          <h2>절차별 최종 결정</h2>
          <div className={css.decisionRow}><div><header><h3>피해금 환급</h3><Badge tone="blue">{refundDecision?.outcome === "submitted" ? "제출 완료" : refundDecision ? "반려 완료" : "결정 전"}</Badge></header><p>금감원 제출 또는 반려</p></div>
            <Link className={linkClass} href={refundReviewHref(incidentId, refundDecision?.outcome ?? "decision")}>{refundDecision ? "환급 결과 보기" : "환급 결정 열기"}</Link></div>
          <div className={css.decisionRow}><div><header><h3>자율배상</h3><Badge tone={compensation.result === "paid" ? "green" : "amber"}>{compensationStatus}</Badge></header><p>승인 시 모의 입금 · 반려 사유 입력 가능</p></div>
            <Link className={linkClass} href={nextDecision}>{compensation.result ? "처리 결과 보기" : preliminaryComplete && !missingResults ? "배상액 계산" : "예비심사 진행"}</Link></div>
        </section>
      </div>
    </div>
  </main>;
}
