"use client";

import Image from "next/image";
import Link from "next/link";
import { Fragment, useState } from "react";
import { analysisHref, type AnalysisScreen } from "../../analysis-routes";
import { compensationApplicationHref } from "../../compensation-application-routes";
import styles from "../../page.module.css";
import { refundReviewHref } from "../../refund-review-routes";
import { InfoCard, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import type { RefundDecision } from "./refund-session";
import css from "./refund-review.module.css";

const items = [
  {
    title: "필수 서류", summary: "2 / 3 제출 · 보완 필요", comparison: "필수 서류 제출 상태", status: "직원 확인 전",
    sources: [["피해구제 신청서", "제출 완료"], ["신분증 사본", "확인 대기"]],
    instruction: "필수 서류의 제출 여부와 신청서에 기재된 정보를 확인하세요.", action: "증빙 원본 열기", destination: "pdf",
  },
  {
    title: "거래 시각 대조", summary: "대화 캡처와 원장 시각이 다름", comparison: "송금 시각 불일치", status: "AI 탐지 · 직원 확인 전",
    sources: [["대화 캡처", "11:42"], ["은행 원장 · TR-002", "11:47"]],
    instruction: "대화에 표시된 시각과 원장의 실제 처리 시각을 대조하세요.", action: "증빙 비교 열기", destination: "discrepancy",
  },
  {
    title: "신청인 확인", summary: "신분증 사본 확인 대기", comparison: "신청인 본인 확인", status: "직원 확인 전",
    sources: [["고객 증빙", "신분증 사본"], ["비교 자료", "신청 정보"]],
    instruction: "신분증 사본과 신청서의 신청인 정보가 일치하는지 확인하세요.", action: "신분증 대조 열기", destination: "identity",
  },
] satisfies { title: string; summary: string; comparison: string; status: string; sources: string[][]; instruction: string; action: string; destination: AnalysisScreen }[];

const assetRoot = "/figma/refund-review";

function Icon({ name }: { name: "chevron" | "info" | "progress-chevron" | "white-arrow" | "arrow" }) {
  const src = name === "arrow" ? "/figma/damage-review/refund-arrow.svg" : `${assetRoot}/${name}.svg`;
  return <Image src={src} width={18} height={18} alt="" />;
}

export function RefundEligibility({ incidentId, decision }: { incidentId: string; decision?: RefundDecision }) {
  const [active, setActive] = useState(1);
  const item = items[active];
  const result = refundReviewHref(incidentId, decision?.outcome ?? "submitted");
  const steps = ["1. 은행 접수", "2. 은행 검토", decision?.outcome === "rejected" ? "3. 환급 반려" : "3. 금감원 제출", "4. 환급 절차 종료"];
  const arrowButton = `${styles.button} ${css.arrowButton}`;

  return <main className={`${styles.main} ${css.eligibility}`}>
    <WorkspaceTitle title="환급 자격·증빙 심사" description="항목별 증빙을 대조하고 금감원 제출 이후 상태를 확인합니다." />
    <nav className={`${work.panel} ${css.related}`} aria-label="연관 업무">
      <Link href={refundReviewHref(incidentId)} aria-current="page" className={styles.button}>피해구제 심사</Link>
      <Link href={refundReviewHref(incidentId, "objection")} className={styles.button}>참고 · 이의제기</Link>
      <Link href={compensationApplicationHref(incidentId)} className={styles.soft}>자율배상 신청서</Link>
    </nav>
    <section className={`${work.panel} ${css.eligibilityCase}`} aria-label="사건 정보">
      <div><strong>사건 RF-2026-0125 · 피해구제</strong><p>{decision ? "환급 결정이 기록됐습니다." : "금감원 제출 이력 예시 · 현재 상세는 직원 검토용입니다."}</p></div>
      <span>{decision?.outcome === "submitted" ? "제출 완료" : decision ? "반려 완료" : "제출 이력 예시"}</span>
    </section>
    <div className={css.eligibilityColumns}>
      <section className={work.panel}>
        <h2>심사 항목</h2><p>항목을 선택하면 관련 근거를 확인할 수 있습니다.</p>
        <div className={css.itemList}>
          {items.map(({ title, summary }, index) => <button key={title} type="button" aria-pressed={index === active}
            aria-controls="refund-evidence" onClick={() => setActive(index)}>
            <span><strong>{title}</strong><small>{summary}</small></span><Icon name="chevron" />
          </button>)}
        </div>
      </section>
      <section className={work.panel} id="refund-evidence">
        <h2>증빙과 확인 결과</h2><p>선택한 항목의 고객 증빙·은행 기록을 비교합니다.</p>
        <div className={css.comparison} aria-live="polite">
          <header><h3>{item.comparison}</h3><span>{item.status}</span></header>
          <div className={css.sourceGrid}>
            {item.sources.map(([label, value]) => <div key={label}><p>{label}</p><strong>{value}</strong></div>)}
          </div>
          <InfoCard label="확인할 사항" description={item.instruction} />
          <Link className={arrowButton} href={analysisHref(incidentId, item.destination)}>{item.action}<Icon name="arrow" /></Link>
        </div>
      </section>
    </div>
    <section className={`${work.panel} ${css.progress}`}>
      <header><h2>금감원 진행 상태</h2><Link className={styles.button} href={result}>{decision ? "결정 결과 보기" : "제출 결과 예시"}</Link></header>
      <ol>{steps.map((label, index) => <Fragment key={label}>
        {index > 0 && <li className={css.stepIcon} aria-hidden="true"><Icon name="progress-chevron" /></li>}
        <li>{label}</li>
      </Fragment>)}</ol>
      <p>{decision?.outcome === "rejected" ? "반려 완료 · 판단 사유와 근거는 결정 결과에서 확인" : "제출 시 환급 절차 종료 · 제출한 근거는 이력에서 확인"}</p>
    </section>
    <footer className={`${work.panel} ${css.eligibilityFooter}`}>
      <p><Icon name="info" />반려·철회 시에도 환급 절차가 종료됩니다.</p>
      <div className={styles.actions}>
        <Link className={arrowButton} href={analysisHref(incidentId, "similar")}>참고 · 유사 사례<Icon name="arrow" /></Link>
        <Link className={`${styles.primary} ${css.arrowButton}`} href={decision ? result : refundReviewHref(incidentId, "decision")}>{decision ? "환급 결과 보기" : "환급 결정 화면"}<Icon name="white-arrow" /></Link>
      </div>
    </footer>
  </main>;
}
