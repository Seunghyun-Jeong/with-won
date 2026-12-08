"use client";

import { useState } from "react";
import { caseReviewHref } from "../case-review-routes";
import { demoIncidents } from "../incident-data";
import { isDemo } from "../employee-service";
import { useEmployeeIncident } from "./incident-summary";
import { demoDetail } from "../figma-links";
import styles from "../page.module.css";
import { ActionLink, CaseBanner, InfoCard, TextLink, WorkspaceTitle } from "./workspace";
import { saveReviewValue, useReviewDraft, useReviewValue } from "./review-ui/review-session";
import work from "./workspace.module.css";

const demoSubtitle = "금융소비자보호센터 · 시연용 사건";

export function PhishingWorkflow() {
  const [requested, setRequested] = useState(false);
  return (
    <main className={styles.main}>
      <WorkspaceTitle trail="신종피싱 대응" title="신종피싱 거래정지" description="팀미션·노쇼 등 거래를 가장한 의심 신고의 경찰 확인과 FIU 회신을 관리합니다." />
      <CaseBanner subtitle={demoSubtitle} state={requested ? "경찰 확인 대기" : "신고 분류 대기"} />
      <div className={`${work.columns} ${work.workflowColumns}`}>
        <section className={work.panel}>
          <h2>기관별 처리 기록</h2>
          <InfoCard label="신고 분류" description="거래를 가장한 신종피싱 의심 · 사례 RF-2026-0125" status={requested ? "경찰 확인 대기" : "신고 분류 대기"} />
          <InfoCard label="경찰 확인" description="전기통신금융사기 통합대응단의 확인 결과를 기록" status={requested ? "확인 요청 기록" : "확인 전"} />
          <InfoCard label="FIU 보고·회신" description="경찰 확인 뒤 거래정지 및 FIU 회신을 별도로 관리" status="보고 전" />
          <InfoCard label="거래정지 상태" description="회신에 따른 유지·종료 결과와 사유를 기록" status={requested ? "임시조치 예시 기록" : "정지 상태 미확인"} />
        </section>
        <section className={work.panel}>
          <h2>신종피싱 조치</h2>
          <InfoCard label="절차 구분" description="이 거래정지 경로에는 법정 피해환급이 자동으로 적용되지 않습니다." />
          {!requested && <div className={`${styles.actions} ${work.intakeActions}`}>
            <button type="button" className={styles.primary} onClick={() => setRequested(true)}>경찰 확인 요청 기록</button>
          </div>}
        </section>
      </div>
      <footer className={`${work.panel} ${work.workflowFooter}`}>
        <p>상태와 금액은 시연용 예시입니다.</p>
        <div className={styles.actions}>
          <TextLink href={demoDetail}>사건 상세</TextLink>
          <TextLink href={caseReviewHref("125", "history")}>처리 이력</TextLink>
        </div>
      </footer>
    </main>
  );
}

const reportStages = ["최초 보고", "중간 보고", "종결 보고"];
const initialReport = [
  ["발견 경위", "접수된 피해 구제 건에서 추가 피해 우려가 확인된 상황을 가정합니다."],
  ["피해 범위", "관련 계좌와 추정 피해 규모를 확인 중입니다."],
  ["최초 조치", "거래 기록을 보존하고 담당자에게 상황을 공유했습니다."],
  ["후속 담당", "보호센터 담당자 · 피해 범위 및 대외 보고 요건 확인"],
];
const reportFields = [initialReport, [
  ["진행 상황", ""], ["확인한 피해 범위", ""], ["추가 조치와 담당자", ""],
], [
  ["최종 피해와 조치 결과", ""], ["종결 사유", ""], ["남은 업무와 인계 사항", ""],
]];

export function IncidentReport({ incidentId }: { incidentId: string }) {
  const [stage, setStage] = useState(0);
  const saved = useReviewValue(incidentId, `incident-report.${stage}.saved`);
  const previous = useReviewValue(incidentId, `incident-report.${stage - 1}.saved`);
  const [draft, setDraft] = useReviewDraft(incidentId, `incident-report.${stage}.draft`);
  const editing: [string, string][] = draft || saved ? JSON.parse(draft || saved) : reportFields[stage];
  const href = `/incidents/${encodeURIComponent(incidentId)}`;
  const example = isDemo && incidentId === "125";
  const live = useEmployeeIncident(incidentId);
  const number = isDemo ? demoIncidents.mine.find(({ id }) => id === incidentId)?.number ?? "—" : live?.incident.incidentNumber ?? "—";

  function save() {
    saveReviewValue(incidentId, `incident-report.${stage}.saved`, JSON.stringify(editing));
    setDraft("");
  }

  return (
    <main className={styles.main}>
      <WorkspaceTitle trail="통합 사건 상세 / 사고 보고" title="사건별 사고 보고" description="사고가 발생한 사건에서 보고 단계별 조치와 확인 내용을 기록합니다.">
        <ActionLink href={href}>사건 상세로</ActionLink>
      </WorkspaceTitle>
      <div className={work.reportBanner}><CaseBanner number={number} subtitle="금융소비자보호센터 · 사건 연계 예시" state="대외 제출 전 검토용" /></div>
      <section className={`${work.panel} ${work.report}`}>
        <div className={`${styles.actions} ${work.reportTabs}`} aria-label="보고 단계">
          {reportStages.map((label, index) => <button key={label} type="button" className={styles.button} aria-pressed={index === stage} onClick={() => setStage(index)}>{label}</button>)}
        </div>
        <h2>{reportStages[stage]}</h2>
        {example ? <div className={work.reportGrid}>{editing.map(([label, value], index) => <label className={work.reportField} key={label}>
          {label}<textarea rows={4} value={value} onChange={(event) => {
            const next = editing.map((field, i) => i === index ? [label, event.target.value] : field);
            setDraft(JSON.stringify(next));
          }} />
        </label>)}</div> : <p>이 사건에는 작성할 수 있는 보고서가 없습니다.</p>}
        {stage > 0 && previous && <details><summary>{reportStages[stage - 1]} 읽기</summary>
          {(JSON.parse(previous) as [string, string][]).map(([label, description]) =>
            <InfoCard key={label} label={label} description={description} />)}
        </details>}
        <div className={work.reportFooter}>
          <p role="status">{draft ? "작성 중인 내용은 이 탭에서 유지됩니다." : saved ? "이 단계의 초안을 저장했습니다." : "보고 대상과 제출 요건은 담당자가 확인합니다."}</p>
          {example && <button type="button" className={styles.primary} onClick={save} disabled={!editing.some(([, value]) => value.trim()) || (!!saved && !draft)}>사고 보고 초안 저장</button>}
        </div>
        <div className={styles.actions}><TextLink href={`${href}#evidence`}>관련 증빙 보기</TextLink><TextLink href={caseReviewHref(incidentId, "history")}>사건 처리 이력</TextLink></div>
      </section>
    </main>
  );
}
