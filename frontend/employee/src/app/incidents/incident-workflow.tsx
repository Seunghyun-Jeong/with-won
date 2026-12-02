"use client";

import { useState } from "react";
import { caseReviewHref } from "../case-review-routes";
import { demoIncidents } from "../incident-data";
import { isDemo } from "../employee-service";
import { demoDetail } from "../figma-links";
import styles from "../page.module.css";
import { supplementHref } from "../supplement-routes";
import { ActionLink, CaseBanner, InfoCard, MoreActions, TextLink, WorkspaceTitle } from "./workspace";
import { saveReviewValue, useReviewDraft, useReviewValue } from "./review-ui/review-session";
import work from "./workspace.module.css";

const demoSubtitle = "금융소비자보호센터 · 시연용 사건";
const intakeStates = {
  oral: ["긴급 신고 접수", "전화·구술 접수", "3영업일 내 제출"],
  written: ["서면 신고 등록", "서면 신고", "정식 서류 확인 필요"],
};

export function IntakeWorkflow() {
  const [channel, setChannel] = useState<keyof typeof intakeStates>();
  const [scope, setScope] = useState("법정 환급만");
  const current = channel ? intakeStates[channel] : undefined;
  return (
    <main className={styles.main}>
      <WorkspaceTitle trail="사건 접수" title="긴급 접수·지급정지" description="전화·영업점 신고부터 금융회사별 지급정지 결과와 정식 서류 접수를 기록합니다." />
      <CaseBanner subtitle={demoSubtitle} state={current?.[0] ?? "신고 접수 전"} />
      <div className={`${work.columns} ${work.workflowColumns}`}>
        <section className={work.panel}>
          <h2>접수·계좌 정보</h2>
          <InfoCard label="신고 경로와 접수번호" description="전화·구술 신고 또는 서면 신고 · 접수번호 RF-2026-0125" status={current?.[1] ?? "미등록"} />
          <InfoCard label="지급정지 대상" description="사기이용 의심계좌 A · 상대 금융회사 · 거래 TR-002" status="미요청" />
          <InfoCard label="정식 서류" description="피해구제신청서·신분증 사본 확인" status={current?.[2] ?? "서류 확인 전"} />
          <InfoCard label="신청한 절차" description="법정 환급과 자율배상 진행 상태는 각각 보관" status={scope} />
        </section>
        <section className={work.panel}>
          <h2>접수 처리</h2>
          <InfoCard label="긴급 신고" description="지급정지 요건을 확인해 즉시 처리합니다. 먼저 신고와 조치를 기록하고 서류를 후속 확인합니다." />
          <InfoCard label="이미 지급정지된 건" description="중복 요청 전에 타 채널 접수번호와 조치 결과를 확인합니다." />
          <div className={`${styles.actions} ${work.intakeActions}`}>
            <button className={channel === "written" ? styles.button : styles.primary} type="button" aria-pressed={channel === "oral"} onClick={() => setChannel("oral")}>전화·구술 접수</button>
            <button className={channel === "written" ? styles.primary : styles.button} type="button" aria-pressed={channel === "written"} onClick={() => setChannel("written")}>서면 접수</button>
          </div>
          {scope === "법정 환급만" && <div className={`${styles.actions} ${work.scopeActions}`}>
            <button className={styles.primary} type="button" onClick={() => setScope("자율배상만")}>자율배상만 표시</button>
            <button className={styles.button} type="button" onClick={() => setScope("법정 환급 + 자율배상")}>동시 신청으로 표시</button>
          </div>}
        </section>
      </div>
      <footer className={`${work.panel} ${work.workflowFooter}`}>
        <p>상태와 금액은 시연용 예시입니다.</p>
        <div className={styles.actions}>
          <TextLink href="/">사건 목록</TextLink>
          <MoreActions label="관련 업무"><TextLink href={isDemo ? supplementHref("125") : "/incidents/mine"}>서류 보완 검토</TextLink>
            <TextLink href="/incidents/phishing">신종피싱 대응</TextLink></MoreActions>
        </div>
      </footer>
    </main>
  );
}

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
          <InfoCard label="경찰이 일반 보이스피싱으로 확인한 경우" description="긴급 접수 화면으로 돌아가 법정 지급정지·피해구제 경로를 검토합니다." />
          {!requested && <div className={`${styles.actions} ${work.intakeActions}`}>
            <button type="button" className={styles.primary} onClick={() => setRequested(true)}>경찰 확인 요청 기록</button>
          </div>}
        </section>
      </div>
      <footer className={`${work.panel} ${work.workflowFooter}`}>
        <p>상태와 금액은 시연용 예시입니다.</p>
        <div className={styles.actions}>
          <TextLink href="/incidents/emergency">긴급 접수</TextLink><TextLink href={demoDetail}>사건 상세</TextLink>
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
  const number = isDemo ? demoIncidents.mine.find(({ id }) => id === incidentId)?.number ?? "—" : "—";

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
