"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { caseReviewHref } from "../../case-review-routes";
import { compensationReviewHref, type CompensationStage } from "../../compensation-review-routes";
import { damageReviewHref } from "../../damage-review-routes";
import { formatWon, serializeTransactions, type DamageTransaction } from "../damage-review-ui/damage-transactions";
import type { RefundResults } from "../damage-review-ui/refund-results";
import { useRefundDecision } from "../refund-review-ui/refund-session";
import { useReviewDraft } from "../review-ui/review-session";
import { MoreActions } from "../workspace";
import work from "../workspace.module.css";
import { calculateCompensation, compensationRate } from "./calculation-review";
import { Back, danger, Page, Panel, primary } from "./review-layout";
import { saveCompensationReview, type CompensationReviewState, type Decision } from "./review-state";
import css from "./compensation-review.module.css";

const approvalExample = "무단이체 정황과 거래별 산정 근거를 확인했습니다.";
const rejectionExample = "신청 거래의 무단이체 근거가 부족합니다.";
const preliminaryEvidence = "예비심사 결과";
const calculationEvidence = "계좌별 배상액 계산 내역";

type DecisionProps = {
  incidentId: string;
  stage: Exclude<CompensationStage, "preliminary" | "refunds" | "ready" | "calculation">;
  transactions: DamageTransaction[];
  refunds: RefundResults;
  review: CompensationReviewState;
  applicationVersion?: number;
};

function DecisionSummary({ rejected, value, reason, evidence }: {
  rejected: boolean; value: string; reason: string; evidence: string;
}) {
  return <section className={css.summary} data-rejected={rejected || undefined}>
    <header><span>{rejected ? "결정" : "최종 배상액"}</span><strong>{value}</strong></header>
    <dl>
      <div><dt>판단 사유</dt><dd>{reason}</dd></div>
      <div><dt>{rejected ? "근거" : "산정 근거"}</dt><dd>{evidence}</dd></div>
    </dl>
  </section>;
}

export function DecisionReview({ incidentId, stage, transactions, refunds, review, applicationVersion }: DecisionProps) {
  const router = useRouter();
  const refundDecision = useRefundDecision(incidentId);
  const [rechecked, setRechecked] = useState(false);
  const count = transactions.length;
  const one = count === 1;
  const { preliminary, decision, result } = review;
  const amount = calculateCompensation(transactions, refunds);
  const finalAmount = formatWon(amount.amount);
  const complete = preliminary?.complete === true && transactions.every(({ account }) => !!refunds[account]);
  const canApprove = complete && preliminary.exclusion === "비해당" && preliminary.duplicate === "해당 없음" && amount.amount > 0;
  const href = (target: CompensationStage) => compensationReviewHref(incidentId, target, count);
  const list = transactions.map(({ id, amount }) => `${id} · ${formatWon(amount)}`).join(" / ");
  const relatedEvidence = one ? `${transactions[0].id} 은행 거래기록` : calculationEvidence;
  const evidenceOptions = [preliminaryEvidence, relatedEvidence];
  const approveSample = one ? "거래기록에서 무단이체 정황과 피해액을 확인했습니다." : approvalExample;
  const reason = decision?.reason || (stage === "reject" || stage === "rejected" ? rejectionExample : approveSample);
  const evidence = decision?.evidence.length ? decision.evidence.join(" · ") : evidenceOptions.join(" · ");
  const history = caseReviewHref(incidentId, "history", count);
  const notice = caseReviewHref(incidentId, "outcome", count);
  const [draft, setDraft] = useReviewDraft(incidentId, `compensation-review.decision-draft.${serializeTransactions(transactions)}`);
  const editing: Decision = draft ? JSON.parse(draft) as Decision : decision ?? { reason: "", evidence: [], outcome: "approve" };

  function submitDecision(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (result) {
      router.push(href(result));
      return;
    }
    const data = new FormData(event.currentTarget);
    const submitter = (event.nativeEvent as SubmitEvent).submitter as HTMLButtonElement | null;
    const action = submitter?.value;
    const next: Decision = {
      reason: String(data.get("reason") ?? "").trim(),
      evidence: data.getAll("evidence").map(String).filter((item) => evidenceOptions.includes(item)),
      outcome: action === "failure-example" ? "approve" : editing.outcome,
    };
    if (!complete) {
      if (action === "failure-example") {
        router.push(href("failed"));
        return;
      }
      router.push(href(preliminary?.complete ? "refunds" : "preliminary"));
      return;
    }
    if (action === "failure-example") {
      if (next.reason && next.evidence.length && canApprove) {
        saveCompensationReview(incidentId, transactions, { ...review, decision: next, result: "failed" });
      }
      router.push(href("failed"));
      return;
    }
    saveCompensationReview(incidentId, transactions, { ...review, decision: next });
    setDraft("");
    const ready = next.reason && next.evidence.length && (next.outcome === "reject" || canApprove);
    router.push(href(ready ? next.outcome : "validation"));
  }

  function finish(outcome: "paid" | "rejected") {
    if (result) {
      router.push(href(result));
      return;
    }
    const expected = outcome === "paid" ? "approve" : "reject";
    if (!complete || !decision?.reason || !decision.evidence.length || decision.outcome !== expected || (outcome === "paid" && !canApprove)) {
      router.push(href("decision"));
      return;
    }
    saveCompensationReview(incidentId, transactions, { ...review, result: outcome });
    router.push(href(outcome));
  }

  if (stage === "decision") return <Page trail="자율배상 / 최종 결정" title={one ? "자율배상 최종 결정 · 피해 거래 1건" : "자율배상 최종 결정"}
    description={one ? "확정 거래와 계산 결과를 바탕으로 담당 직원이 결정합니다." : "담당 직원이 배상비율, 산정 근거와 판단 사유를 확인하고 최종 결정을 기록합니다."}
    actions={<>
      <Back href={href("calculation")}>계산 내역</Back>
      {result ? <Link className={primary} href={href(result)}>처리 결과 보기</Link> : <>
        {!one && <MoreActions label="시연 옵션"><button form="compensation-decision" type="submit" value="failure-example">모의 입금 실패 상태</button></MoreActions>}
        <button className={primary} form="compensation-decision" type="submit">결정 검토</button>
      </>}
    </>}>
    <form key={JSON.stringify(decision)} id="compensation-decision" className={work.columns} onSubmit={submitDecision}>
      <Panel title="결정 근거" items={one ? [
        ["확정 거래", list], ["환급금 차감", formatWon(amount.deducted)], ["최종 배상액", `${finalAmount} · 배상비율 ${compensationRate}%`],
      ] : [
        ["신청서 상태", applicationVersion ? `직원 확정본 v${applicationVersion}` : "직원 확정본 확인 전"],
        ["예비심사", preliminary?.complete ? "사건별 적용 제외 및 거래별 무단이체·과실 점검 완료" : "확정 필요"],
        ["최종 배상액", `${finalAmount} · 배상비율 ${compensationRate}%`],
        ["산정 내역", `대상 ${formatWon(amount.total)} · 환급금 차감 ${formatWon(amount.deducted)}`],
      ]} />
      <Panel title="판단 사유 및 근거">
        <label className={css.formCard}><strong>결정 유형</strong>
          <select value={editing.outcome} disabled={!!result} onChange={(event) => setDraft(JSON.stringify({
            ...editing, outcome: event.target.value === "reject" ? "reject" : "approve",
          }))}><option value="approve">승인</option><option value="reject">반려</option></select>
        </label>
        <label className={css.formCard}><strong>판단 사유 · 필수</strong>
          <textarea name="reason" rows={5} value={editing.reason} onChange={(event) => setDraft(JSON.stringify({ ...editing, reason: event.target.value }))}
            placeholder={one ? approveSample : "판단 사유를 입력해 주세요."} disabled={!!result} />
        </label>
        <div className={`${css.formCard} ${css.checks}`} role="group" aria-label="결정 근거">
          <strong>근거 · 필수</strong>
          {evidenceOptions.map((option) => <label key={option}>
            <input type="checkbox" name="evidence" value={option} checked={editing.evidence.includes(option)} disabled={!!result}
              onChange={(event) => setDraft(JSON.stringify({ ...editing, evidence: event.target.checked
                ? [...editing.evidence, option] : editing.evidence.filter((item) => item !== option) }))} />{option}
          </label>)}
        </div>
        {!one && <div className={css.formCard}><strong>실패 시</strong><p>처리 결과를 확인하고 다시 시도할 수 있습니다.</p></div>}
      </Panel>
    </form>
  </Page>;

  if (stage === "validation") return <Page trail="자율배상 / 결정" title="자율배상 결정 · 입력 확인"
    description="판단 사유와 근거를 입력한 뒤 승인 또는 반려를 확인할 수 있습니다."
    actions={<Back href={href("decision")}>사유·근거 수정</Back>}>
    <div className={work.columns}>
      <Panel title="확인 필요" items={[
        ["판단 사유 · 필수", decision?.reason || "판단 사유를 입력해 주세요."],
        ["근거 · 필수", decision?.evidence.length ? evidence : "예비심사 또는 계산 내역을 선택해 주세요."],
        ...(decision?.outcome === "approve" && !canApprove ? [["승인 조건", "적용 제외, 중복 신청 여부와 배상액을 확인해 주세요."] as const] : []),
      ]} />
      <Panel title="입력 완료 예시" items={[["승인 사유", approvalExample], ["반려 사유", rejectionExample], ["선택 근거", evidenceOptions.join(" · ")]]} />
    </div>
  </Page>;

  if (stage === "approve" || stage === "reject") {
    const rejected = stage === "reject";
    const back = <Back href={href("decision")}>{one ? "최종 결정" : "돌아가기"}</Back>;
    const confirm = <button type="button" className={rejected && !one ? danger : primary} onClick={() => finish(rejected ? "rejected" : "paid")}>
      {rejected ? "반려 확정" : one ? "승인 및 모의 입금" : `${finalAmount} 승인 및 모의 입금`}
    </button>;
    return <Page trail={one ? rejected ? "자율배상 / 반려" : "자율배상 / 승인 확인" : "검토 및 확인"}
      title={`자율배상 ${rejected ? "반려" : "승인"} 확인${one ? " · 피해 거래 1건" : ""}`}
      description={rejected ? one ? "반려 판단 사유와 근거를 확인합니다." : "반려 사유와 증빙 근거를 확인합니다." :
        one ? "확정 거래, 승인 근거 및 모의 입금액을 확인합니다." : "최종 배상액과 승인 근거를 확인합니다."}
      note={one ? undefined : rejected ? "반려 결과와 고객 통지 상태는 다음 화면에서 확인합니다." :
        "승인하면 모의 입금이 실행됩니다. 입금 결과와 고객 통지 상태는 결과 화면에서 확인합니다."}
      actions={<>{back}{confirm}</>}>
      {one ? <div className={work.columns}>
        <Panel title={rejected ? "결정 대상" : "승인 대상"} items={[
          ["확정 거래", list], ...(!rejected ? [["모의 입금 예정액", finalAmount] as const] : []),
        ]} />
        <Panel title={rejected ? "반려 사유 및 근거" : "판단 사유 및 근거"} items={[[rejected ? "판단 사유" : "사유", reason], ["근거", evidence]]} />
      </div> : <DecisionSummary rejected={rejected} value={rejected ? "자율배상 반려" : finalAmount} reason={reason} evidence={evidence} />}
    </Page>;
  }

  const overview = damageReviewHref(incidentId);
  const isRejected = stage === "rejected";
  const isFailed = stage === "failed";
  const isRecorded = result === stage;
  const status = isRecorded ? "발송 완료" : "발송 완료 예시";
  const approval = `승인 · 배상비율 ${compensationRate}%`;
  const headings = {
    paid: [one ? "자율배상 모의 입금 완료 · 피해 거래 1건" : "자율배상 모의 입금 결과",
      one ? "담당 직원이 승인한 거래의 처리 결과입니다." : "담당 직원의 최종 결정과 모의 입금 결과를 확인합니다."],
    rejected: ["자율배상 반려 · 고객 통지", "담당 직원의 반려 결과와 고객 통지를 확인합니다."],
    failed: ["자율배상 모의 입금 실패", "모의 입금 처리에 실패했습니다. 최신 상태를 다시 확인할 수 있습니다."],
  }[stage];
  const refundStatus = refundDecision?.outcome === "submitted" ? "제출 완료" : refundDecision ? "반려 완료" : "진행 중";

  return <Page trail="자율배상 / 처리 결과" title={headings[0]} description={headings[1]} actions={isFailed ? <>
    <Back href={overview}>종합 심사</Back><button type="button" className={primary} onClick={() => {
      if (result === "paid" || result === "rejected") router.push(href(result));
      else setRechecked(true);
    }}>처리 결과 재확인</button>
  </> : <>
    <Link className={isRejected || one ? primary : `${primary} ${css.outline}`} href={history}>사건 처리 이력</Link>
    {!one && !isRejected && <Link className={primary} href={notice}>통지·사건 상태 확인</Link>}
  </>}>
    <div className={work.columns}>
      {isFailed ? <>
        <Panel title="처리 상태" items={[["최종 결정", approval], ["입금 처리 대상", finalAmount],
          ["모의 입금", "실패 · 입금 미완료"], ["고객 통지", "대기"]]} />
        <Panel title="다음 작업" items={[["입금 상태 확인", "성공이 확인된 경우에만 입금 완료와 확정 금액을 표시합니다."]]}>
          {rechecked && <p role="status" className={css.error}>입금 완료 기록이 없습니다. 입금 미완료 상태를 유지합니다.</p>}
        </Panel>
      </> : isRejected ? <>
        <Panel title="절차 결과" items={[["환급", refundStatus], ["자율배상", isRecorded ? "반려 완료 · 판단 사유 및 근거 기록" : "반려 완료 예시"]]} />
        <Panel title="통지 및 종결" items={[["고객 통지", "반려 결과 통지 상태는 처리 이력에서 확인합니다."], ["사건 상태", "진행 중"]]} />
      </> : one ? <>
        <Panel title="모의 입금" items={[["거래", transactions[0].id], ["입금액", finalAmount], ["처리 결과", isRecorded ? "모의 입금 완료" : "모의 입금 완료 예시"]]} />
        <Panel title="고객 통지" items={[["발송 상태", status]]} />
      </> : <>
        <Panel title="최종 결정 및 모의 입금" items={[["최종 결정", approval], ["모의 입금액", finalAmount],
          ["처리 결과", isRecorded ? "모의 입금 완료" : "모의 입금 완료 예시"], ["고객 통지", status]]} />
        <Panel title="자율배상 결정 기록" items={[["승인 사유", reason], ["판단 근거", evidence]]} />
      </>}
    </div>
  </Page>;
}
