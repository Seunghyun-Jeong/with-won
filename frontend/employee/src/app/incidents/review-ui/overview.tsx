"use client";

import Link from "next/link";
import { useState } from "react";
import { analysisHref, type AnalysisScreen } from "../../analysis-routes";
import styles from "../../page.module.css";
import { ActionLink, WorkspaceTitle } from "../workspace";
import { ReviewIcon, Tag } from "./review-shared";
import { useReviewValue } from "./review-session";
import css from "./review.module.css";

export const originalFiles = [
  ["대화 캡처", "대화캡처_02.png", "chat"],
  ["이체확인증", "이체내역_03.png", "transfer"],
  ["사건사고사실확인원", "확인원_01.pdf", "pdf"],
  ["통화 녹음", "통화녹음_01.mp3", "audio"],
] as const;

export function AnalysisOverview({ incidentId }: { incidentId: string }) {
  const [selected, setSelected] = useState(0);
  const notes = useReviewValue(incidentId, "memo");
  const outcome = useReviewValue(incidentId, "discrepancy-result");
  const lastNote = notes ? JSON.parse(notes)[0]?.text as string : "";
  const href = (screen: AnalysisScreen) => analysisHref(incidentId, screen);
  return <main className={`${styles.main} ${css.overview}`}>
    <WorkspaceTitle title="AI 분석 결과·증빙 검토">
      <Link href="/" className={styles.button}><ReviewIcon name="back" />사건 목록</Link>
    </WorkspaceTitle>
    <section className={css.metaGrid} aria-label="사건 정보">
      <div><p>사건번호</p><div className={css.inlineGroup}><b>RF-2026-0125</b><Tag tone="green">내 담당 사건</Tag></div></div>
      <div><p>피해금액</p><span>2,650,000원</span></div>
      <div><p>대조 거래</p><b>3건</b></div>
      <div><p>표시 중인 분석</p><b>직전 완료 · R-004</b></div>
      <Tag tone="amber">확인 필요 2건</Tag>
    </section>
    <div className={css.warningBar}>
      <ReviewIcon name="alert" /><strong>최근 재분석 R-005 실패</strong>
      <span>분석 서비스 응답 시간이 초과되어 직전 완료 결과를 표시합니다.</span><ActionLink href={href("reanalysis")}>재분석 범위 선택</ActionLink>
    </div>
    <section className={css.aiSummary}>
      <div className={css.rowBetween}><div className={css.inlineGroup}><h2>AI 요약</h2><Tag tone="purple">AI 생성 · 확인 전</Tag></div><strong>R-004</strong></div>
      <p>대화 캡처와 원장의 시각이 서로 다릅니다. 캡처 시각의 의미는 확인이 필요합니다.</p>
    </section>
    <div className={css.overviewColumns}>
      <section className={css.reviewQueue}>
        <header className={css.rowBetween}><h2>검토 목록</h2><Tag tone="neutral">2건</Tag></header>
        <div>
          <button className={css.queueItem} aria-pressed={selected === 0} onClick={() => setSelected(0)} type="button">
            <div><Tag tone="amber">불일치</Tag><strong>송금 시각 불일치</strong><small>거래 TR-002</small></div>
            <ReviewIcon name={selected === 0 ? "next" : "next-muted"} />
          </button>
          <Link className={css.queueItem} href={href("reanalysis")}>
            <div><Tag tone="red">읽기 실패</Tag><strong>녹음 읽기 실패</strong><small>통화녹음_02.mp3</small></div>
            <ReviewIcon name="next-muted" />
          </Link>
        </div>
      </section>
      <section className={css.reviewFinding}>
        <div className={css.rowBetween}><h2>송금 시각 불일치</h2><Tag tone="amber">{outcome ? "직원 검토 완료" : "AI 탐지 · 미확정"}</Tag></div>
        <p>TR-002 · 송금 600,000원</p>
        <div className={css.timeComparison}>
          <div><b>고객 제출 대화 캡처</b><strong>11:42</strong><p>이체 완료 메시지 표시 시각</p></div>
          <div><b>은행 원장</b><strong>11:47</strong><p>거래 TR-002 처리 시각</p></div>
        </div>
        <section className={css.findingChecklist}>
          <h3>담당자가 확인할 내용</h3>
          <ul><li>캡처에 표시된 시각이 송금 알림 시각인지 확인</li><li>이체확인증과 거래번호 TR-002 대조</li></ul>
        </section>
        <section className={css.relatedExample}>
          <div className={css.inlineGroup}><h3>참고 · 유사 사례</h3><small>익명 예시 · CASE-DEMO-07</small></div>
          <h3>알림과 원장 시각이 달랐던 사례</h3>
          <dl><div><dt>같은 점</dt><dd>대화 캡처와 원장의 시각이 달랐습니다.</dd></div>
            <div><dt>다른 점</dt><dd>참고 사례는 알림 시각으로 확인됐고, 현재 사건은 확인 중입니다.</dd></div></dl>
        </section>
      </section>
      <aside className={css.evidenceQueue}>
        <header><h2>증빙 원본</h2></header>
        <div>
          {originalFiles.map(([label, file, route]) => <div className={css.evidenceItem} key={route}>
            <div><strong>{label}</strong><p>{file}</p></div>
            <ActionLink href={href(route) + "?from=overview"}>열기</ActionLink>
          </div>)}
          <section className={css.recentMemo}>
            <div className={css.rowBetween}><h2>담당자 메모</h2><ActionLink href={href("memo") + "?from=overview"}>메모 열기</ActionLink></div>
            <strong>최근 검토 메모</strong>
            <p>{lastNote || "캡처에 표시된 11:42가 송금 알림 시각인지 원본에서 확인할 예정입니다."}</p>
          </section>
        </div>
      </aside>
    </div>
  </main>;
}
