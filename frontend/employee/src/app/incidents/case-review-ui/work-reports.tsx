"use client";

import Image from "next/image";
import Link from "next/link";
import { useRef, useState } from "react";
import { caseReviewHref, dailyWorkHref, periodicReportHref } from "../../case-review-routes";
import styles from "../../page.module.css";
import { supplementHref } from "../../supplement-routes";
import { ActionLink, WorkspaceTitle } from "../workspace";
import { saveReviewValue, useReviewValue } from "../review-ui/review-session";
import work from "../workspace.module.css";
import css from "./case-review.module.css";

const metricLabels = ["접수", "완료", "진행", "지연"] as const;
const dailyCategories = [
  ["피해구제", 4, 2, 1, 1], ["이의제기", 1, 1, 0, 0], ["책임분담", 2, 1, 1, 0],
] as const;
const totals = metricLabels.map((_, index) => dailyCategories.reduce((total, [, ...counts]) => total + counts[index], 0));

export function DailyWork() {
  return <main className={`${styles.main} ${css.wide} ${css.daily}`}>
    <WorkspaceTitle title="일일 업무 현황" description="오늘 접수·완료·진행·지연 현황과 확인할 사건을 살펴봅니다.">
      <ActionLink href={periodicReportHref} primary>정기 보고서 작성</ActionLink>
    </WorkspaceTitle>
    <p className={css.dailyDate}>기준일 2026.11.26　·　부서 집계 예시</p>
    <div className={css.metrics}>{metricLabels.map((label, index) =>
      <section className={work.panel} key={label}><p>{label}</p><strong>{totals[index]}건</strong><span>선택 기간</span></section>)}</div>
    <div className={`${css.split} ${css.dailyColumns}`}>
      <section className={work.panel}>
        <h2>업무별 처리 현황</h2>
        <table className={css.workTable}>
          <thead><tr><th scope="col">업무</th>{metricLabels.map((label) => <th scope="col" key={label}>{label}</th>)}</tr></thead>
          <tbody>{dailyCategories.map(([label, ...scores]) =>
            <tr key={label}><th scope="row">{label}</th>{scores.map((score, index) => <td key={metricLabels[index]}>{score}</td>)}</tr>)}</tbody>
        </table>
        <p className={css.tableNote}>기간에 포함된 사건의 업무별 집계입니다.</p>
      </section>
      <section className={work.panel}>
        <h2>오늘 확인할 업무</h2><p>지연 건의 원인과 다음 조치를 확인합니다.</p>
        <div className={`${work.infoCard} ${css.delayed}`}><b>지연 1건 · 피해구제</b>
          <strong>RF-2026-0125 · 고객 증빙 보완 대기</strong>
          <p>보완 요청과 재제출 여부를 확인합니다.</p>
          <div className={styles.actions}><ActionLink href="/incidents/125">사건 상세</ActionLink>
            <ActionLink href={supplementHref("125", "history")}>재제출 확인</ActionLink></div>
        </div>
        <p className={css.tableNote}>집계 기준은 화면 상단의 날짜입니다.</p>
      </section>
    </div>
    <footer className={`${work.panel} ${css.footer} ${css.dailyFooter}`}>
      <p><Image src="/figma/outcomes/info.svg" alt="" width={18} height={18} />
        일일 집계는 운영 확인용입니다. 기간별 보고서는 정기 보고서 작성에서 확인합니다.</p>
      <div className={styles.actions}>
        <Link href={caseReviewHref("125", "report")} className={`${styles.button} ${css.arrowLink}`}>개별 보고서
          <Image src="/figma/outcomes/arrow.svg" alt="" width={18} height={18} /></Link>
        <Link href="/" className={`${styles.primary} ${css.arrowLink}`}>사건 목록
          <Image src="/figma/outcomes/arrow-white.svg" alt="" width={18} height={18} /></Link>
      </div>
    </footer>
  </main>;
}

const periods = {
  "월간": { label: "2026년 11월", counts: [128, 92, 27, 9] },
  "주간": { label: "2026년 11월 23일~29일", counts: [31, 22, 7, 2] },
  "분기": { label: "2026년 4분기", counts: [368, 271, 77, 20] },
  "반기": { label: "2026년 하반기", counts: [741, 566, 139, 36] },
  "연간": { label: "2026년", counts: [1480, 1134, 283, 63] },
} as const;
type Period = keyof typeof periods;

function exampleDraft(period: Period) {
  const { label, counts: [received, done, active, delayed] } = periods[period];
  return [
    `1. 개요\n${label} 금융소비자보호센터의 ${period} 업무 집계입니다.\n`,
    `2. 처리 성과\n${received}건을 접수했습니다. 완료 ${done}건, 진행 ${active}건, 지연 ${delayed}건입니다.\n`,
    "3. 지연 원인\n증빙 보완 대기 및 처리 단계별 확인이 필요한 건을 점검합니다.\n",
    "4. 다음 조치와 비용\n지연 건의 재제출 여부와 담당자 조치 일정을 확인합니다. 비용은 별도 확인이 필요합니다.",
  ].join("\n");
}

export function PeriodicReport() {
  const [period, setPeriod] = useState<Period>("월간");
  const [drafts, setDrafts] = useState<Partial<Record<Period, string>>>({});
  const [message, setMessage] = useState("");
  const preview = useRef<HTMLDialogElement>(null);
  const key = `periodic-report.${period}`;
  const stored = useReviewValue("department", key);
  const draft = drafts[period] ?? stored;
  const data = periods[period];

  function update(value: string) {
    setDrafts((current) => ({ ...current, [period]: value }));
    setMessage("");
  }

  return <main className={`${styles.main} ${css.wide} ${css.periodic}`}>
    <WorkspaceTitle trail="업무 보고 / 정기 보고서" title="정기 업무 보고서 작성"
      description="월간을 기본으로 선택하고, 필요한 기간의 집계로 Word 보고서 초안을 작성합니다.">
      <ActionLink href={dailyWorkHref}>업무 현황으로</ActionLink>
    </WorkspaceTitle>
    <ol className={`${work.panel} ${css.reportSteps}`}>
      <li>보고 기간 선택</li><li>AI 초안 생성·검토</li><li>초안 저장·Word 미리보기</li>
    </ol>
    <div className={`${css.split} ${css.reportColumns}`}>
      <section className={work.panel}>
        <h2>보고 기간</h2>
        <div className={css.periodButtons}>{(Object.keys(periods) as Period[]).map((option) =>
          <button type="button" key={option} className={option === period ? styles.primary : styles.button} aria-pressed={option === period}
            onClick={() => { setPeriod(option); setMessage(""); }}>{option}</button>)}</div>
        <div className={css.periodMeta}><strong>{data.label}</strong><p>금융소비자보호센터 · 부서 집계 예시</p></div>
        <h3>보고서에 반영할 지표</h3>
        <div className={css.periodMetrics}>{metricLabels.map((label, index) =>
          <div className={work.infoCard} key={label}><p>{label}</p><strong>{data.counts[index]}건</strong></div>)}</div>
        <p>부서 단위 통계 · 개인별 사건 정보 제외</p>
      </section>
      <section className={work.panel}>
        <h2>보고서 초안</h2>
        {drafts[period] !== undefined || stored ? <div className={css.generated}>
          <label>편집 가능한 초안<textarea value={draft} onChange={(event) => update(event.target.value)} /></label>
          <div className={styles.actions}>
            <button type="button" className={styles.primary} disabled={!draft.trim()} onClick={() => {
              saveReviewValue("department", key, draft.trim());
              setMessage("이 기간의 초안을 저장했습니다.");
            }}>초안 저장</button>
            <button type="button" className={styles.button} disabled={!draft.trim()} onClick={() => preview.current?.showModal()}>Word 미리보기</button>
          </div>
          {message && <p role="status">{message}</p>}
        </div> : <div className={css.emptyDraft}>
          <h3>{period} 업무 보고서를 작성하세요</h3><p>개요, 처리 성과, 지연 원인, 다음 조치와 비용을 포함합니다.</p>
          <button type="button" className={styles.primary} onClick={() => update(exampleDraft(period))}>AI 초안 생성</button>
        </div>}
      </section>
    </div>
    <p className={css.reportFootnote}>시연용 집계와 AI 초안입니다. 초안 저장과 Word 미리보기는 이 브라우저에서 확인할 수 있습니다.</p>
    <dialog ref={preview} className={css.dialog} aria-labelledby="word-preview-title">
      <header className={css.dialogHeader}><div><h2 id="word-preview-title">Word 미리보기</h2><p>{data.label} · 금융소비자보호센터</p></div>
        <button type="button" className={styles.button} onClick={() => preview.current?.close()}>닫기</button></header>
      <article className={css.wordPage}><h3>{period} 업무 보고서</h3><p>{draft}</p></article>
    </dialog>
  </main>;
}
