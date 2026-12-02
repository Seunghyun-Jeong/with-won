import Link from "next/link";
import type { ReactNode } from "react";
import { analysisHref, type AnalysisScreen } from "../../analysis-routes";
import { caseReviewHref } from "../../case-review-routes";
import { damageReviewHref } from "../../damage-review-routes";
import { Pill } from "../../incident-list";
import { demoIncidents } from "../../incident-data";
import { isDemo } from "../../employee-service";
import { prototype } from "../../figma-links";
import styles from "../../page.module.css";
import { refundReviewHref } from "../../refund-review-routes";
import { supplementHref } from "../../supplement-routes";
import { ActionLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import detail from "./page.module.css";
import { LiveEvidence } from "./live-evidence";
import { ConfirmedDamageAmount } from "../damage-review-ui/confirmed-damage-amount";
import { RefundStatus } from "../refund-review-ui/refund-status";
import { completedCases } from "../case-review-ui/completed-cases-data";

const evidence = [
  ["사건사고사실확인원", "확인원_01.pdf", "266:8"],
  ["이체확인증", "이체내역_03.png", "266:1010"],
  ["대화 캡처", "대화캡처_02.png", "266:1479"],
  ["통화 녹음", "통화녹음_01.mp3", "266:483"],
];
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

export function IncidentDetail({ incidentId, reviewBackground = false, reportVersions }: {
  incidentId: string; reviewBackground?: boolean; reportVersions?: ReactNode;
}) {
  const href = (node: string) => {
    const screen = screens[node];
    return screen ? analysisHref(incidentId, screen) : prototype(node);
  };
  const row = isDemo ? (reviewBackground ? completedCases.find(({ id }) => id === incidentId) : undefined)
    ?? demoIncidents.mine.find(({ id }) => id === incidentId) : undefined;
  const example = isDemo && incidentId === "125";
  const number = isDemo ? row?.number ?? "—" : "—";
  const received = isDemo ? row?.received.replaceAll("-", ".") ?? "—" : "—";
  const total = isDemo ? row?.amount ?? "—" : "—";

  return (
    <main className={`${styles.main} ${detail.detail} ${reviewBackground ? detail.reviewBackground : ""}`}>
      <WorkspaceTitle trail={reviewBackground ? undefined : <><Link href="/incidents/mine">사건 목록</Link><span> ›　{number}</span></>}
        title={reviewBackground ? "통합 사건 보고서" : "통합 사건 상세"}
        description={reviewBackground ? "사건 요약, 증빙, 거래 대조와 절차별 진행 상황을 확인합니다." : undefined}>
        <div className={styles.actions}>{reviewBackground ? <>
          <ActionLink href="/incidents/mine">사건 목록</ActionLink>
          <ActionLink href={caseReviewHref(incidentId, "report-edit")} primary>보고서 편집</ActionLink>
        </> : <>
          <ActionLink href={refundReviewHref(incidentId)}>피해구제 심사</ActionLink>
          <ActionLink href={href("402:29")}>AI 근거 확인</ActionLink>
          <ActionLink href={caseReviewHref(incidentId, "report-edit")}>보고서 편집</ActionLink>
          <ActionLink href={damageReviewHref(incidentId)} primary>환급·자율배상 심사</ActionLink>
        </>}</div>
      </WorkspaceTitle>
      <section className={`${work.panel} ${detail.summary}`} aria-label="사건 정보">
        <div><p>사건번호</p><strong>{number}</strong>{isDemo && row && <Pill value="내 담당 사건" />}</div>
        <div><p>접수일</p><strong>{received}</strong></div>
        <div><p>{reviewBackground ? "피해금액" : "신청 피해액"}</p><strong>{total}</strong>{example && !reviewBackground && <small>거래 3건</small>}</div>
        {!reviewBackground && <div><p>확정 피해액</p>{example ? <ConfirmedDamageAmount incidentId={incidentId} /> : <strong>—</strong>}</div>}
        <div><p>확인 필요</p><strong>{example ? "2항목" : "—"}</strong></div>
      </section>
      <div className={detail.columns}>
        <div className={detail.stack}>
          <section className={`${work.panel} ${detail.timeline}`}>
            <header><h2>사건 요약과 타임라인</h2><ActionLink href={href("62:2830")}>AI 분석 열기</ActionLink></header>
            {example ? <>
              <div className={detail.overview}><Pill value="AI 초안 · 검토용" />전화로 송금을 유도한 사건입니다. 대화 캡처와 원장에 표시된 송금 관련 시각이 다릅니다.</div>
              <div className={detail.timelineList}>
                <ul>
                  <li><time>11:28</time>의심 전화 수신 · 통화 녹음</li>
                  <li><time>11:42</time>이체 완료 메시지 · 대화 캡처</li>
                  <li><time>11:47</time>거래 TR-002 처리 · 은행 원장</li>
                </ul>
                <ActionLink href={href("560:944")}>타임라인 편집</ActionLink>
              </div>
            </> : <><p>등록된 사건 요약이 없습니다.</p><p>표시할 타임라인이 없습니다.</p></>}
          </section>
          <section className={`${work.panel} ${detail.evidence}`} id="evidence">
            <header>
              <h2>증빙 원본</h2>
              <div className={styles.actions}>
                <Link className={styles.soft} href={href("560:1087")}>은행 보안 기록</Link>
                <Link className={styles.soft} href={href("560:1017")}>증빙 분류 수정</Link>
              </div>
            </header>
            <table>
              <thead><tr><th>자료</th><th>파일</th><th>열람</th></tr></thead>
              <tbody>{!isDemo ? <LiveEvidence incidentId={incidentId} /> : example ? evidence.map(([label, file, node]) =>
                <tr key={file}><th>{label}</th><td>{file}</td><td><ActionLink href={href(node)}>원본 보기</ActionLink></td></tr>,
              ) : <tr><td colSpan={3}>표시할 증빙 자료가 없습니다.</td></tr>}</tbody>
            </table>
          </section>
          <section className={`${work.panel} ${detail.transactions}`} id="transactions">
            <header><h2>거래 대조</h2><Link className={styles.soft} href={href("287:1013")}>불일치 검토</Link></header>
            <table>
              <thead><tr><th>거래</th><th>고객 자료</th><th>은행 원장</th><th>대조 결과</th></tr></thead>
              <tbody>{example ? transactions.map(([id, customer, bank, result]) =>
                <tr key={id} data-mismatch={customer !== bank}><th>{id}</th><td>{customer}</td><td>{bank}</td><td><Pill value={result} /></td></tr>,
              ) : <tr><td colSpan={4}>표시할 거래 대조 내역이 없습니다.</td></tr>}</tbody>
            </table>
          </section>
        </div>
        <div className={detail.stack}>
          <section className={work.panel}>
            <h2>절차별 진행</h2>
            <div className={detail.procedure}><strong>환급</strong>{example ? <RefundStatus incidentId={incidentId} /> : <Pill value={row?.refund} />}</div>
            <div className={detail.procedure}><strong>자율배상</strong><Pill value={row?.compensation} /></div>
          </section>
          <section className={`${work.panel} ${detail.documents}`}>
            <header><h2>필수 서류</h2>{example && <Pill value="2 / 3 제출" />}</header>
            {required.map(([label, status]) => <div key={label} className={detail.procedure}>
              <strong>{label}</strong><Pill value={example ? reviewBackground && label === "신분증 사본" ? "보완 필요" : status : undefined} />
            </div>)}
          </section>
          <section className={`${work.panel} ${detail.records}`}>
            <h2>확인과 기록</h2>
            <div className={styles.actions}>
              <ActionLink href={href("287:8")}>본인 신분증 대조</ActionLink>
              {reviewBackground && <ActionLink href={href("287:1013")}>증빙 불일치</ActionLink>}
              <ActionLink href={href("287:1515")}>담당자 메모</ActionLink>
              <ActionLink href={supplementHref(incidentId)}>보완 요청 검토</ActionLink>
            </div>
            <div className={styles.actions}>
              {reviewBackground ? <ActionLink href={damageReviewHref(incidentId)} primary>환급·자율배상 심사</ActionLink>
                : <ActionLink href={`/incidents/${encodeURIComponent(incidentId)}/report`} primary>참고 · 사고 보고</ActionLink>}
            </div>
          </section>
        </div>
      </div>
      {reportVersions}
    </main>
  );
}
