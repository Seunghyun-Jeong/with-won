"use client";

import Link from "next/link";
import { analysisHref } from "../../analysis-routes";
import { caseReviewHref, completedCasesHref } from "../../case-review-routes";
import { compensationReviewHref } from "../../compensation-review-routes";
import styles from "../../page.module.css";
import { refundReviewHref } from "../../refund-review-routes";
import { supplementHref } from "../../supplement-routes";
import { supportHref } from "../../support-routes";
import { Back, Page, Panel, primary, type ReviewItem } from "../compensation-review-ui/review-layout";
import { useSupplementRequest } from "../supplement-ui/supplement-workflow";
import { ActionLink, CaseBanner, InfoCard, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { recordCaseNotice, useCaseOutcome } from "./case-state";
import css from "./case-review.module.css";
import { completedCases } from "./completed-cases-data";

function caseNumber(incidentId: string) {
  return `RF-2026-${incidentId.padStart(4, "0")}`;
}

export function CaseOutcome({ incidentId, one }: { incidentId: string; one?: boolean }) {
  const outcome = useCaseOutcome(incidentId, one);
  const history = caseReviewHref(incidentId, "history", outcome.count);
  const label = outcome.closed ? "종결" : "진행 중";
  return <Page trail="사건 관리 / 통지 및 종결" title="고객 결과 통지·사건 종결"
    description="신청한 절차별 결정 및 종결 상태를 확인합니다." caseNumber={caseNumber(incidentId)}
    actions={<>
      <Back href={history}>사건 처리 이력</Back>
      <Link className={primary} href={completedCasesHref}>처리 완료 목록</Link>
      {outcome.ready && !outcome.closed && <button type="button" className={styles.button}
        onClick={() => recordCaseNotice(incidentId, outcome.noticeKey)}>모의 통지 기록 및 종결</button>}
    </>}>
    <div className={work.columns}>
      <Panel title="신청 절차별 상태" items={[
        ["환급", outcome.refund], ["자율배상", outcome.compensation], ["신청하지 않은 절차", "종결 판정에서 제외"],
      ]} />
      <Panel title="통지 및 종결 결과">
        <InfoCard label="고객 통지" description={outcome.closed ? "통지 기록 완료" : outcome.ready ? "결과 통지 기록 대기" : "고객 통지 기록 조회"} />
        <InfoCard label="사건 상태" description={label} />
        {outcome.closed ? <InfoCard label="종결 결과" description="처리 완료 목록에서 확인할 수 있습니다." /> :
          <Link className={`${work.infoCard} ${css.infoLink}`} href={`/incidents/${incidentId}`}>
            <strong>미완료 절차가 있는 경우</strong><p>진행 중인 절차는 사건 상세에서 확인할 수 있습니다.</p>
          </Link>}
      </Panel>
    </div>
  </Page>;
}

export function CaseHistory({ incidentId, one }: { incidentId: string; one?: boolean }) {
  const outcome = useCaseOutcome(incidentId, one);
  const request = useSupplementRequest(incidentId);
  const solo = useSupplementRequest(incidentId, true);
  const sample = completedCases.find(({ id }) => id === incidentId);
  const outcomeHref = caseReviewHref(incidentId, "outcome", outcome.count);
  const supplementEntry = caseReviewHref(incidentId, "supplements", outcome.count);
  const supplementRequests = [request, solo].filter((entry) => entry !== undefined);
  const ongoing = outcome.closed ? "종결" : "진행 중";
  const records = [
    { label: "피해구제 접수", note: `시스템 · ${sample?.received.replaceAll("-", ".") ?? "2026.11.23 10:42"}`, status: "접수 완료", href: `/incidents/${incidentId}` },
    ...(!sample ? (supplementRequests.length ? supplementRequests : [undefined]).map((entry) => ({
      label: `${entry?.stage === "waiting" ? "보완 요청 발송" : "보완 서류 재제출"}${entry === solo && solo ? " · 자율배상" : ""}`,
      note: entry ? `김다은 · ${entry.draft.material}` : "김다은 · 서류 재확인 예시",
      status: entry?.stage === "waiting" ? "재제출 대기" : entry ? "검토 완료" : "재제출 접수",
      href: supplementEntry,
    })) : []),
    ...(outcome.refundDecision ? [{
      label: "피해환급 결정", note: outcome.refundDecision.reason, status: outcome.refund,
      href: refundReviewHref(incidentId, outcome.refundDecision.outcome),
    }] : []),
    ...(outcome.compensationReview.result ? [{
      label: "자율배상 결정", note: outcome.compensationReview.decision?.reason ?? "판단 근거 및 처리 결과",
      status: outcome.compensation, href: compensationReviewHref(incidentId, outcome.compensationReview.result, outcome.count),
    }] : []),
  ];
  const record = ({ label, note, status, href }: { label: string; note: string; status: string; href: string }) => (
    <div className={css.record} key={label}><div><strong>{label}</strong><p>{note}</p></div>
      <b>{status}</b><Link href={href} aria-label={`${label} 열기`}>열기</Link></div>
  );

  return <main className={`${styles.main} ${css.wide}`}>
    <WorkspaceTitle trail="처리 이력" title="사건별 업무 처리 이력"
      description="사건 접수부터 보완, 심사 결정, 통지, 종결까지 처리 결과를 확인합니다.">
      <ActionLink href={caseReviewHref(incidentId, "report")}>통합 사건 보고서</ActionLink>
    </WorkspaceTitle>
    <CaseBanner number={caseNumber(incidentId)} subtitle="금융소비자보호센터 · 담당 사건" state="최근 처리 상태" />
    <div className={`${css.split} ${css.history}`}>
      <section className={work.panel}>
        <h2>업무별 처리 기록</h2><p>사건 {caseNumber(incidentId)} · 항목을 열어 원본 기록을 확인하세요.</p>
        <div className={css.recordList}>
          {records.map(record)}
          <div className={css.lastRecord}>{record({ label: "고객 결과 통지·종결", note: "고객 통지 및 남은 절차 확인", status: ongoing, href: outcomeHref })}
            <div className={css.procedureStatus}><span>환급 · {outcome.refund}</span><span>자율배상 · {outcome.compensation}</span></div>
          </div>
        </div>
      </section>
      <section className={work.panel}>
        <h2>조회 범위</h2><p>업무 단계별 상태와 관련 근거를 확인합니다.</p>
        <div className={css.recordList}>
          <InfoCard label="처리 상태" description="보완 요청, 심사 결정 및 고객 통지 결과를 확인할 수 있습니다." />
          <InfoCard label="권한 및 자료 보관" description="상세 자료 조회 범위와 보관기간은 권한·보안 안내에서 확인할 수 있습니다." />
          {!sample && <Link className={`${styles.soft} ${css.historyFilter}`} href={supplementEntry}>보완 요청 이력만 보기</Link>}
        </div>
      </section>
    </div>
    <footer className={`${work.panel} ${css.footer}`}>
      <p>시연용 예시 · 입력한 결과는 이 브라우저 탭에서 확인할 수 있습니다.</p>
      <div className={styles.actions}>
        <ActionLink href={`${supportHref("permissions")}?incident=${encodeURIComponent(incidentId)}`}>권한·보안 안내</ActionLink>
        <ActionLink href={completedCasesHref} primary>처리 완료 목록</ActionLink>
      </div>
    </footer>
  </main>;
}

export function SupplementHistory({ incidentId, one }: { incidentId: string; one?: boolean }) {
  const request = useSupplementRequest(incidentId);
  const solo = useSupplementRequest(incidentId, true);
  const entries = [request, solo].filter((entry) => entry !== undefined);
  const rows: ReviewItem[] = entries.length ? entries.flatMap((entry): ReviewItem[] => {
    const targets = [entry.draft.refund && "환급", entry.draft.compensation && "자율배상"].filter(Boolean).join("·");
    const suffix = entries.length > 1 ? entry === solo ? " · 요청 #03" : " · 요청 #02" : "";
    return [
      [`보완 요청 발송${suffix}`, `${entry.draft.material} · ${targets} · ${entry.draft.due.replaceAll("-", ".")}`],
      [`고객 재제출${suffix}`, entry.stage === "waiting" ? "고객 재제출 대기" : "제출본 확인 완료"],
    ];
  }) : [["보완 요청 발송", "이체확인증 원본 · 대상 절차와 제출 기한 기록 예시"], ["고객 재제출", "고객 답변 및 비교할 제출 버전 조회"]];
  const soloHref = supplementHref(incidentId, solo?.stage === "waiting" ? "compensation-waiting" : "compensation-review");
  const commonHref = supplementHref(incidentId, request?.stage === "waiting" ? "waiting" : "history");
  return <Page trail="사건 관리 / 처리 이력" title="사건 처리 이력 · 보완 요청"
    description="보완 요청과 고객의 재제출 기록을 확인합니다." caseNumber={caseNumber(incidentId)}
    actions={<>
      <Back href={caseReviewHref(incidentId, "history", one ? 1 : undefined)}>전체 이력</Back>
      <Back href={analysisHref(incidentId, "history")}>AI 변경 이력</Back>
      <Link className={primary} href={solo && !request ? soloHref : commonHref}>보완 요청·답변 이력</Link>
      {request && solo && <Back href={soloHref}>자율배상 요청 이력</Back>}
    </>}>
    <div className={work.columns}>
      <Panel title="보완 요청 이력" items={rows} />
      <Panel title="조회 기준" items={[["선택된 유형", "보완 요청"], ["원본 증빙", "담당 권한 확인 후 사건 상세에서 열람"]]} />
    </div>
  </Page>;
}
