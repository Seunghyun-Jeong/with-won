"use client";

import Link from "next/link";
import { useEffect, useState, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { analysisHref, type AnalysisScreen } from "../../analysis-routes";
import { compensationApplicationHref } from "../../compensation-application-routes";
import { compensationReviewHref } from "../../compensation-review-routes";
import { caseReviewHref } from "../../case-review-routes";
import { damageReviewHref } from "../../damage-review-routes";
import { applicationStatusLabel } from "../../incident-data";
import { Pill } from "../../incident-list";
import { demoRowsForView, useDemoAssignedIds } from "../../demo-assignments";
import { countNeedsCheck, errorState, getIncidentAnalysis, isDemo, type IncidentAnalysis } from "../../employee-service";
import { useEmployeeIncident } from "../incident-summary";
import { prototype } from "../../figma-links";
import styles from "../../page.module.css";
import { refundReviewHref } from "../../refund-review-routes";
import { supplementHref } from "../../supplement-routes";
import { ActionLink, MoreActions, TextLink, WorkspaceTitle } from "../workspace";
import { SummarySentences, TimelineList } from "../review-ui/analysis-findings";
import { CaseNotes } from "../review-ui/case-notes";
import { LiveCaseNotes } from "../review-ui/live-case-notes";
import { EvidenceList, NextCaseAction } from "../review-ui/incident-workbench";
import work from "../workspace.module.css";
import detail from "./page.module.css";
import { LiveEvidence, LiveIdentityCompare } from "./live-evidence";
import { formatWon } from "../damage-review-ui/damage-transactions";
import { ConfirmedDamageAmount } from "../damage-review-ui/confirmed-damage-amount";
import { RefundStatus } from "../refund-review-ui/refund-status";
import { completedCases } from "../case-review-ui/completed-cases-data";

const transactions = [
  ["TR-001", "11:31 · 1,800,000원", "11:31 · 1,800,000원", "일치"],
  ["TR-002", "11:42 · 600,000원", "11:47 · 600,000원", "시각 불일치"],
  ["TR-003", "11:52 · 250,000원", "11:52 · 250,000원", "일치"],
];
const required = [
  ["피해구제신청서", "제출 완료"], ["사건사고사실확인원", "제출 완료"],
  ["신분증 사본", "신분증 대조 필요"], ["자율배상 신청서", "해당 절차 필수"],
];

const screens: Partial<Record<string, AnalysisScreen>> = {
  "402:29": "approval", "62:2830": "overview", "560:944": "timeline",
  "560:1087": "security", "560:1017": "classification", "287:1013": "discrepancy",
  "287:8": "identity", "287:1515": "memo", "266:8": "pdf", "266:1010": "transfer",
  "266:1479": "chat", "266:483": "audio",
};

// 같은 화면의 요약과 "확인 필요" 칸이 /analysis를 한 번만 부르도록 위에서 한 번 불러 내려 준다.
function useIncidentAnalysis(incidentId: string) {
  const router = useRouter();
  const [analysis, setAnalysis] = useState<IncidentAnalysis>();
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    if (isDemo) return;
    const controller = new AbortController();
    getIncidentAnalysis(incidentId, controller.signal).then(setAnalysis).catch((error: unknown) => {
      if (controller.signal.aborted) return;
      if (errorState(error) === "session") router.replace("/incidents/status?state=session");
      else setFailed(true);
    });
    return () => controller.abort();
  }, [incidentId, router]);
  return { analysis, failed };
}

function LiveSummary({ incidentId, analysis, failed, timelineHref }: { incidentId: string; analysis?: IncidentAnalysis; failed: boolean; timelineHref: string }) {
  if (failed) return <p role="alert">AI 분석 결과를 불러오지 못했습니다.</p>;
  if (!analysis) return <p role="status">AI 분석 결과를 불러오는 중입니다.</p>;
  return <>
    <SummarySentences summary={analysis.summary} incidentId={incidentId} />
    <div className={detail.timelineList}><TimelineList events={analysis.events} incidentId={incidentId} /><TextLink href={timelineHref}>타임라인 편집</TextLink></div>
  </>;
}

export function IncidentDetail({ incidentId, reviewBackground = false, reportVersions }: {
  incidentId: string; reviewBackground?: boolean; reportVersions?: ReactNode;
}) {
  const href = (node: string) => {
    const screen = screens[node];
    return screen ? analysisHref(incidentId, screen) : prototype(node);
  };
  const assignedIds = useDemoAssignedIds();
  const row = isDemo ? (reviewBackground ? completedCases.find(({ id }) => id === incidentId) : undefined)
    ?? demoRowsForView("mine", assignedIds).find(({ id }) => id === incidentId) : undefined;
  const example = isDemo && incidentId === "125";
  const live = useEmployeeIncident(incidentId);
  const [identityOpen, setIdentityOpen] = useState(false);
  const { analysis, failed } = useIncidentAnalysis(incidentId);
  const applicationLabel = (type: "REFUND" | "COMPENSATION") =>
    applicationStatusLabel(live?.applications?.find(({ applicationType }) => applicationType === type)?.status);
  const damage = live?.damageSummary;
  const number = isDemo ? row?.number ?? "—" : live?.incident.incidentNumber ?? "—";
  const received = isDemo ? row?.received.replaceAll("-", ".") ?? "—" : live?.incident.submittedAt?.slice(0, 10).replaceAll("-", ".") ?? "—";
  const total = isDemo ? row?.amount ?? "—" : damage ? formatWon(damage.claimedAmount) : "—";

  return (
    <main className={`${styles.main} ${detail.detail} ${reviewBackground ? detail.reviewBackground : ""}`}>
      <WorkspaceTitle trail={reviewBackground ? undefined : <><Link href="/incidents/mine">사건 목록</Link><span> ›　{number}</span></>}
        title={reviewBackground ? "통합 사건 보고서" : "통합 사건 상세"}
        description={reviewBackground ? "사건 요약, 증빙, 거래 대조와 절차별 진행 상황을 확인합니다." : undefined}>
        <div className={styles.actions}>{reviewBackground ? <>
          <TextLink href="/incidents/mine">사건 목록</TextLink>
          <ActionLink href={caseReviewHref(incidentId, "report-edit")} primary>보고서 편집</ActionLink>
        </> : <>
          {example ? <NextCaseAction incidentId={incidentId} /> : <ActionLink href={href("62:2830")} primary>AI 분석 보기</ActionLink>}
          <MoreActions>
            <TextLink href={caseReviewHref(incidentId, "report-edit")}>보고서 편집</TextLink>
            <TextLink href={`/incidents/${encodeURIComponent(incidentId)}/report`}>사고 보고</TextLink>
            <TextLink href={caseReviewHref(incidentId, "history")}>사건 처리 이력</TextLink>
          </MoreActions>
        </>}</div>
      </WorkspaceTitle>
      <section className={`${work.panel} ${detail.summary}`} aria-label="사건 정보">
        <div><p>사건번호</p><strong>{number}</strong>{(isDemo ? row : live?.permissions.assignedToMe) && <Pill value="내 담당 사건" />}</div>
        <div><p>접수일</p><strong>{received}</strong></div>
        <div><p>{reviewBackground ? "피해금액" : "신청 피해액"}</p><strong>{total}</strong>{!reviewBackground && (example ? <small>거래 3건</small> : damage && <small>거래 {damage.claimedCount}건</small>)}</div>
        {!reviewBackground && <div><p>확정 피해액</p>{example ? <ConfirmedDamageAmount incidentId={incidentId} /> : <>
          <strong>{damage ? formatWon(damage.confirmedAmount) : "—"}</strong>{damage && <small>확정 {damage.confirmedCount}건</small>}
        </>}</div>}
        <div><p>확인 필요</p><strong>{example ? "2항목" : !isDemo && analysis ? `${countNeedsCheck(analysis)}항목` : "—"}</strong></div>
      </section>
      <div className={detail.columns}>
        <div className={detail.stack}>
          <section className={`${work.panel} ${detail.timeline}`}>
            <header><h2>사건 요약과 타임라인</h2><TextLink href={href("62:2830")}>AI 분석</TextLink></header>
            {example ? <>
              <div className={detail.overview}><Pill value="AI 초안 · 검토용" />전화로 송금을 유도한 사건입니다. 대화 캡처와 원장에 표시된 송금 관련 시각이 다릅니다.</div>
              <div className={detail.timelineList}>
                <ul>
                  <li><time>11:28</time>의심 전화 수신 · 통화 녹음</li>
                  <li><time>11:42</time>이체 완료 메시지 · 대화 캡처</li>
                  <li><time>11:47</time>거래 TR-002 처리 · 은행 원장</li>
                </ul>
                <TextLink href={href("560:944")}>타임라인 편집</TextLink>
              </div>
            </> : isDemo ? <><p>등록된 사건 요약이 없습니다.</p><p>표시할 타임라인이 없습니다.</p></>
              : <LiveSummary incidentId={incidentId} analysis={analysis} failed={failed} timelineHref={href("560:944")} />}
          </section>
          <section className={`${work.panel} ${detail.evidence}`} id="evidence">
            <header>
              <h2>증빙 원본</h2>
              <MoreActions label="증빙 작업">
                <TextLink href={href("560:1087")}>은행 보안 기록</TextLink>
                <TextLink href={href("560:1017")}>증빙 분류 수정</TextLink>
                {isDemo ? <TextLink href={href("287:8")}>신분증 대조</TextLink>
                  : <button type="button" className={work.textLink} onClick={() => setIdentityOpen(true)}>신분증 대조</button>}
              </MoreActions>
            </header>
            {example ? <EvidenceList incidentId={incidentId} /> : <table>
              <thead><tr><th>자료</th><th>파일</th><th>열람</th></tr></thead>
              <tbody>{!isDemo ? <LiveEvidence incidentId={incidentId} /> : <tr><td colSpan={3}>표시할 증빙 자료가 없습니다.</td></tr>}</tbody>
            </table>}
          </section>
          <section className={`${work.panel} ${detail.transactions}`} id="transactions">
            <header><h2>거래 대조</h2><TextLink href={href("287:1013")}>불일치 검토</TextLink></header>
            <table>
              <thead><tr><th>거래</th><th>고객 자료</th><th>은행 원장</th><th>대조 결과</th></tr></thead>
              <tbody>{example ? transactions.map(([id, customer, bank, result]) =>
                <tr key={id} data-mismatch={customer !== bank}><th>{id}</th><td>{customer}</td><td>{bank}</td><td><Pill value={result} /></td></tr>,
              ) : <tr><td colSpan={4}>표시할 거래 대조 내역이 없습니다.</td></tr>}</tbody>
            </table>
          </section>
        </div>
        <div className={detail.stack}>
          <section className={`${work.panel} ${detail.records}`} id="case-records">
            <h2>담당자 메모와 기록</h2>
            {example ? <CaseNotes incidentId={incidentId} historyHref={caseReviewHref(incidentId, "history")} /> :
              isDemo ? <TextLink href={href("287:1515")}>담당자 메모</TextLink> : <LiveCaseNotes incidentId={incidentId} notes={live?.notes ?? []} />}
          </section>
          <section className={work.panel}>
            <h2>절차별 진행</h2>
            <div className={detail.procedure}><TextLink href={refundReviewHref(incidentId)}>피해구제 심사</TextLink>{example ? <RefundStatus incidentId={incidentId} /> : <Pill value={isDemo ? row?.refund : applicationLabel("REFUND")} />}</div>
            <div className={detail.procedure}><TextLink href={compensationApplicationHref(incidentId)}>자율배상</TextLink><Pill value={isDemo ? row?.compensation : applicationLabel("COMPENSATION")} /></div>
            {!isDemo && <div className={detail.procedure}><TextLink href={compensationReviewHref(incidentId)}>자율배상 심사</TextLink></div>}
            <div className={detail.procedure}><TextLink href={damageReviewHref(incidentId)}>환급·자율배상 심사 종합</TextLink></div>
          </section>
          <section className={`${work.panel} ${detail.documents}`}>
            <header><h2>필수 서류</h2>{example && <Pill value="2 / 3 제출" />}</header>
            {required.map(([label, status]) => <div key={label} className={detail.procedure}>
              <strong>{label}</strong><Pill value={example ? reviewBackground && label === "신분증 사본" ? "보완 필요" : status : undefined} />
            </div>)}
            <div className={styles.actions}>
              <TextLink href={supplementHref(incidentId)}>보완 요청·재제출</TextLink>
              <TextLink href={href("402:29")}>AI 근거 검토</TextLink>
            </div>
          </section>
        </div>
      </div>
      {reportVersions}
      {!isDemo && identityOpen && <LiveIdentityCompare incidentId={incidentId} onClose={() => setIdentityOpen(false)} />}
    </main>
  );
}
