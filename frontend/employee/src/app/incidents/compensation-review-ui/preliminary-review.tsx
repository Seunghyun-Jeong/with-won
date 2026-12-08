"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { compensationReviewHref } from "../../compensation-review-routes";
import { damageReviewHref } from "../../damage-review-routes";
import { formatWon, serializeTransactions, type DamageTransaction } from "../damage-review-ui/damage-transactions";
import type { RefundResults } from "../damage-review-ui/refund-results";
import { useReviewDraft } from "../review-ui/review-session";
import work from "../workspace.module.css";
import { Back, Page, Panel, primary, secondary } from "./review-layout";
import { saveCompensationReview, type CompensationReviewState, type Preliminary } from "./review-state";
import css from "./compensation-review.module.css";

export function PreliminaryReview({ incidentId, transactions, refunds, review }: {
  incidentId: string;
  transactions: DamageTransaction[];
  refunds: RefundResults;
  review: CompensationReviewState;
}) {
  const router = useRouter();
  const one = transactions.length === 1;
  const [stored, setStored] = useReviewDraft(incidentId, `compensation-review.preliminary-draft.${serializeTransactions(transactions)}`);
  const draft: Omit<Preliminary, "complete"> = stored ? JSON.parse(stored) : review.preliminary ?? {
    exclusion: "비해당",
    duplicate: "해당 없음",
    reason: one ? "이체확인증과 은행 거래기록을 대조했습니다." : "",
    checked: one ? transactions.map(({ id }) => id) : [],
  };
  const [saved, setSaved] = useState(false);
  const overview = damageReviewHref(incidentId);
  const locked = !!review.result;
  const ready = draft.exclusion !== "확인 필요" && draft.duplicate !== "확인 필요" &&
    draft.reason.trim() !== "" && transactions.every(({ id }) => draft.checked.includes(id));

  function save(complete: boolean) {
    if (review.result) {
      router.push(compensationReviewHref(incidentId, review.result, transactions.length));
      return;
    }
    if (complete && !ready) return;
    saveCompensationReview(incidentId, transactions, { preliminary: { ...draft, reason: draft.reason.trim(), complete } });
    setStored("");
    setSaved(true);
    if (complete) router.push(compensationReviewHref(incidentId, "refunds", transactions.length));
  }

  function toggle(id: string, checked: boolean) {
    update({ checked: checked ? [...draft.checked, id] : draft.checked.filter((item) => item !== id) });
  }

  function update(changes: Partial<Preliminary>) {
    setStored(JSON.stringify({ ...draft, ...changes }));
    setSaved(false);
  }

  const choices = <div className={css.fields}>
    <label className={css.formCard}><strong>{one ? "적용 제외" : "사건 단위 · 적용 제외"}</strong>
      <select disabled={locked} value={draft.exclusion} onChange={(event) => update({ exclusion: event.target.value })}>
        <option>비해당</option><option>해당</option><option>확인 필요</option>
      </select>
    </label>
    <label className={css.formCard}><strong>중복 신청</strong>
      <select disabled={locked} value={draft.duplicate} onChange={(event) => update({ duplicate: event.target.value })}>
        <option>해당 없음</option><option>해당</option><option>확인 필요</option>
      </select>
    </label>
  </div>;
  const reason = <label className={css.formCard}><strong>확인 사유·근거</strong>
    <textarea rows={5} disabled={locked} value={draft.reason} placeholder="이체확인증과 은행 기록을 비교해 사유와 근거를 기록합니다."
      onChange={(event) => update({ reason: event.target.value })} />
  </label>;
  const checks = <div className={`${css.formCard} ${css.checks}`}>
    <strong>거래 단위 · 무단이체 정황 및 고객 과실 점검</strong>
    {transactions.map(({ id, amount }) => <label key={id}>
      <input type="checkbox" disabled={locked} checked={draft.checked.includes(id)} onChange={(event) => toggle(id, event.target.checked)} />
      <span>{id} · {one ? formatWon(amount) : id === "TR-002" ? "추가 인증·경고 응답 확인 / 보안 기록" : "무단이체 정황 확인 / 은행 거래 원장"}</span>
    </label>)}
  </div>;
  const complete = <button type="button" className={primary} disabled={!ready && !locked} onClick={() => save(true)}>
    {locked ? "처리 결과 보기" : one ? "예비심사 확정" : "예비심사 완료"}
  </button>;

  return <Page trail="자율배상 / 예비심사" title={one ? "자율배상 예비심사 · 피해 거래 1건" : "자율배상 예비심사"}
    description="확정 피해 거래의 증빙을 대조하고 점검 결과를 확정합니다."
    actions={<><Back href={overview}>심사 종합</Back>
      {!locked && <button type="button" className={secondary} onClick={() => save(false)}>임시 저장</button>}{complete}</>}>
    <div className={work.columns}>
      <Panel title="사건별 점검" items={[[ "계좌별 환급 결과", `${transactions.filter(({ account }) => refunds[account]).length} / ${transactions.length}건 확인` ]]}>{choices}</Panel>
      <Panel title="거래별 점검">{checks}{reason}</Panel>
    </div>
    <p role="status">{saved ? "예비심사 내용을 임시 저장했습니다." : stored ? "작성 중인 내용은 이 탭에서 유지됩니다." : "필수 항목과 거래별 점검 결과 입력 후 완료할 수 있습니다."}</p>
  </Page>;
}
