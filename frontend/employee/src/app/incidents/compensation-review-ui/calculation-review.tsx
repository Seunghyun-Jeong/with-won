"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { compensationReviewHref, type CompensationStage } from "../../compensation-review-routes";
import { damageReviewHref } from "../../damage-review-routes";
import { damageTotal, damageTransactions, formatWon, type DamageTransaction } from "../damage-review-ui/damage-transactions";
import { recordRefundResults, type RefundResults } from "../damage-review-ui/refund-results";
import work from "../workspace.module.css";
import { Back, Page, Panel, primary, type ReviewItem } from "./review-layout";
import css from "./compensation-review.module.css";

const exampleNoticeDate = "2026-12-07";
export const compensationRate = 50;

export function calculateCompensation(transactions: DamageTransaction[], refunds: RefundResults) {
  const total = damageTotal(transactions);
  const deducted = transactions.reduce((sum, { account, amount }) =>
    sum + Math.min(amount, refunds[account]?.amount ?? 0), 0);
  const base = total - deducted;
  return { total, deducted, base, amount: Math.floor(base * compensationRate / 100) };
}

type CalculationProps = {
  incidentId: string;
  transactions: DamageTransaction[];
  refunds: RefundResults;
  preliminaryComplete: boolean;
};

export function RefundRegistration({ incidentId, transactions, refunds, preliminaryComplete }: CalculationProps) {
  const router = useRouter();
  const [error, setError] = useState("");
  const pending = transactions.filter(({ account }) => !refunds[account]);
  const count = transactions.length;
  const one = count === 1;
  const transactionItems = transactions.map(({ id, account, amount }) =>
    [id, `피해액 ${formatWon(amount)} · ${one ? "수취 " : ""}계좌 ••${account}`] as const);
  const refundItems = transactions.map(({ account }) => [`계좌 ••${account}`,
    refunds[account] ? `${formatWon(refunds[account].amount)} · 등록 완료` : "미등록"] as const);
  const next = compensationReviewHref(incidentId, "ready", count);
  const preliminary = compensationReviewHref(incidentId, "preliminary", count);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!preliminaryComplete) {
      router.push(preliminary);
      return;
    }
    const form = new FormData(event.currentTarget);
    const updated = { ...refunds };
    for (const { account, amount: maximum } of pending) {
      const raw = String(form.get(`amount-${account}`) ?? "").trim();
      const amount = Number(raw);
      const date = String(form.get(`date-${account}`) ?? "");
      if (!raw || !Number.isSafeInteger(amount) || amount < 0 || amount > maximum || !date) {
        setError(`계좌 ••${account}의 피해액 범위 내 환급금과 통지일을 입력해 주세요.`);
        return;
      }
      updated[account] = { amount, date };
    }
    if (pending.length) recordRefundResults(incidentId, updated);
    router.push(next);
  }

  return <Page trail="환급·자율배상 / 환급 결과" title={`계좌별 환급 결과 등록 · 피해 거래 ${count}건`}
    description={one ? "예비심사가 확정됐습니다. 필수 계좌의 환급 결과를 등록해 주세요." : "예비심사를 확정한 뒤 미등록 계좌의 환급 결과와 통지일을 저장합니다."}
    actions={<><Back href={damageReviewHref(incidentId)}>심사 종합</Back>
      <button type="submit" form="account-refunds" className={primary}>{pending.length ? "환급 결과 저장" : "계산 조건 확인"}</button>
    </>}>
    <form id="account-refunds" className={work.columns} onSubmit={submit}>
      <Panel title={one ? "확정 거래" : "확정 거래 및 예비심사"}
        items={[...transactionItems, ["예비심사", preliminaryComplete ? "확정 완료" : "확정 필요"]]} />
      <Panel title={one ? "환급 결과 입력" : "계좌별 환급 결과"} items={refundItems}>
        {pending.map(({ account, amount, refund }) => <div key={account} className={css.formCard}>
          <strong>환급금 및 통지일 입력{pending.length > 1 ? ` · ••${account}` : ""}</strong>
          <div className={css.fields}>
            <label className={css.field}>환급금 (원)<input type="number" name={`amount-${account}`} aria-label={`계좌 ${account} 환급금`}
              min="0" max={amount} step="1" inputMode="numeric" required defaultValue={refund ?? ""} /></label>
            <label className={css.field}>통지일<input type="date" name={`date-${account}`} aria-label={`계좌 ${account} 통지일`}
              defaultValue={exampleNoticeDate} required /></label>
          </div>
        </div>)}
        {pending.length > 0 && <div className={css.formCard}><strong>저장 전</strong><p>계산 및 승인 대기</p></div>}
        {error && <p role="alert" className={css.error}>{error}</p>}
      </Panel>
    </form>
  </Page>;
}

export function CalculationReview({ incidentId, stage, transactions, refunds, preliminaryComplete }: CalculationProps & { stage: "ready" | "calculation" }) {
  const count = transactions.length;
  const one = count === 1;
  const missing = transactions.some(({ account }) => !refunds[account]);
  const nextStage: CompensationStage = !preliminaryComplete ? "preliminary" : missing ? "refunds" : "calculation";
  const nextUrl = compensationReviewHref(incidentId, nextStage, count);
  const amount = calculateCompensation(transactions, refunds);
  const history = transactions.map(({ id, account, amount }) =>
    [id, `${formatWon(amount)} · ${one ? "수취 " : ""}계좌 ••${account}`] as const);

  if (stage === "ready") return <Page trail="자율배상 / 산정 조건" title={`배상액 계산 가능 · 피해 거래 ${count}건`}
    description={preliminaryComplete && !missing ? "예비심사와 필수 계좌별 환급 결과가 모두 확정됐습니다." : "배상액을 계산하기 전에 예비심사와 필수 계좌별 환급 결과를 확인합니다."}
    actions={<Link className={primary} href={nextUrl}>{nextStage === "calculation" ? "배상액 계산" : nextStage === "refunds" ? "환급 결과 등록" : "예비심사 확인"}</Link>}>
    <div className={work.columns}>
      <Panel title="확정 피해 거래" items={history} />
      <Panel title="확정 조건" items={[
        ["예비심사", preliminaryComplete ? "확정 완료" : "확정 필요"],
        ...transactions.map(({ account }) => [`계좌 ••${account}`, refunds[account] ? `${formatWon(refunds[account].amount)} · 등록 완료` : "미등록"] as const),
        ["산정", nextStage === "calculation" ? "계산 가능" : "대기"],
      ]} />
    </div>
  </Page>;

  const details: ReviewItem[] = one ? [
    ["포함", `${transactions[0].id} · ${formatWon(amount.total)}`],
    ["환급금 차감", `${transactions[0].id} · ${formatWon(amount.deducted)}`],
  ] : [
    ...transactions.map(({ id, account, amount }) =>
      [`거래 ${id} · 포함`, `피해액 ${formatWon(amount)} · 환급금 ${formatWon(refunds[account]?.amount ?? 0)}`] as const),
    ...damageTransactions.filter((transaction) => !transactions.includes(transaction)).map(({ id }) =>
      [`거래 ${id} · 제외`, "비대상 거래 · 증빙 대조 결과"] as const),
  ];
  const summary: ReviewItem[] = one ? [
    ["배상 기준 금액", formatWon(amount.base)], ["배상비율", `${compensationRate}%`],
  ] : [
    ["배상 대상 금액", formatWon(amount.total)], ["대상 거래 환급금 차감", `−${formatWon(amount.deducted)}`],
    ["배상 기준 금액 / 배상비율", `${formatWon(amount.base)} × ${compensationRate}%`],
  ];
  return <Page trail="자율배상 / 배상액 계산" title={one ? "자율배상 계산 완료 · 피해 거래 1건" : "자율배상 배상액 계산 완료"}
    description={one ? "확정한 피해 거래와 해당 계좌의 환급 결과를 반영했습니다." : "제외 거래와 대상 거래의 환급금 차감 내역을 검토합니다."}
    actions={<>
      <Back href={compensationReviewHref(incidentId, "ready", count)}>{one ? "산정 조건" : "계산 조건"}</Back>
      <Link className={primary} href={nextStage === "calculation" ? compensationReviewHref(incidentId, "decision", count) : nextUrl}>
        {nextStage === "calculation" ? one ? "최종 결정" : "자율배상 최종 결정" : "산정 조건 충족하기"}
      </Link>
    </>}>
    <div className={work.columns}>
      <Panel title="거래별 산정 근거" items={details} />
      <Panel title="배상액 계산 결과" items={[...summary, ["최종 배상액", formatWon(amount.amount)]]} />
    </div>
  </Page>;
}
