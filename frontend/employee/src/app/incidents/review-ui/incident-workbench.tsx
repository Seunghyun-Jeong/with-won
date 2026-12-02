"use client";

import { analysisHref } from "../../analysis-routes";
import { caseReviewHref } from "../../case-review-routes";
import { compensationReviewHref } from "../../compensation-review-routes";
import { damageReviewHref } from "../../damage-review-routes";
import { refundReviewHref } from "../../refund-review-routes";
import { supplementHref } from "../../supplement-routes";
import { useCaseOutcome } from "../case-review-ui/case-state";
import { useConfirmedTransactions } from "../damage-review-ui/damage-transactions";
import { useSupplementRequest } from "../supplement-ui/supplement-workflow";
import { ActionLink, TextLink } from "../workspace";
import { EvidencePreview } from "./review-dialogs";
import { useReviewValue } from "./review-session";
import css from "./case-notes.module.css";

const evidence = [
  ["사건사고사실확인원", "확인원_01.pdf", "pdf"],
  ["이체확인증", "이체내역_03.png", "transfer"],
  ["대화 캡처", "대화캡처_02.png", "chat"],
  ["통화 녹음", "통화녹음_01.mp3", "audio"],
] as const;

export function EvidenceList({ incidentId }: { incidentId: string }) {
  return <div className={css.evidenceList}>
    {evidence.map(([title, file, screen]) => <details key={screen} name={`evidence-${incidentId}`}>
      <summary><strong>{title}</strong><span>{file}</span></summary>
      <EvidencePreview screen={screen} />
      <div className={css.actions}><TextLink href={analysisHref(incidentId, screen)}>전체 화면에서 열기</TextLink>
        <TextLink href="#case-records">메모 작성</TextLink></div>
    </details>)}
  </div>;
}

export function NextCaseAction({ incidentId }: { incidentId: string }) {
  const outcome = useCaseOutcome(incidentId);
  const confirmed = useConfirmedTransactions(incidentId);
  const finding = useReviewValue(incidentId, "discrepancy-result");
  const request = useSupplementRequest(incidentId);
  const compensationRequest = useSupplementRequest(incidentId, true);
  const supplement = [request?.stage === "reviewed" && "history", compensationRequest?.stage === "reviewed" && "compensation-review"].find(Boolean);
  let href = analysisHref(incidentId);
  let label = "증빙 검토 시작";

  if (outcome.closed || outcome.ready) {
    href = caseReviewHref(incidentId, outcome.closed ? "history" : "outcome", outcome.count);
    label = outcome.closed ? "처리 이력 확인" : "통지·종결 검토";
  } else if (supplement === "history" || supplement === "compensation-review") {
    href = supplementHref(incidentId, supplement);
    label = "재제출 검토";
  } else if (request?.stage === "waiting" || compensationRequest?.stage === "waiting") {
    href = supplementHref(incidentId, request?.stage === "waiting" ? "waiting" : "compensation-waiting");
    label = "보완 요청 상태 확인";
  } else if (outcome.refundDecision && outcome.compensationReview.result === "failed") {
    href = compensationReviewHref(incidentId, "failed", outcome.count);
    label = "모의 입금 결과 확인";
  } else if (outcome.refundDecision) {
    href = damageReviewHref(incidentId);
    label = "자율배상 심사 이어가기";
  } else if (confirmed?.length) {
    href = refundReviewHref(incidentId);
    label = "피해환급 심사";
  } else if (finding || request?.stage === "resumed") {
    href = damageReviewHref(incidentId, "select");
    label = "피해 거래 확인";
  }
  return <ActionLink href={href} primary>{label}</ActionLink>;
}
