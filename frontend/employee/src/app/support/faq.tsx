"use client";

import { useState } from "react";
import Link from "next/link";
import { analysisHref } from "../analysis-routes";
import { compensationApplicationHref } from "../compensation-application-routes";
import { damageReviewHref } from "../damage-review-routes";
import { isDemo } from "../employee-service";
import styles from "../page.module.css";
import { supplementHref } from "../supplement-routes";
import { supportHref, supportSections } from "../support-routes";
import { SupportLink } from "./support-ui";
import css from "./support.module.css";

const categories = ["전체", "접수·배정", "AI·증빙", "보완·심사", "권한·보안"] as const;

type Category = (typeof categories)[number];
type FaqEntry = {
  category: Exclude<Category, "전체">;
  question: string;
  answer: string;
  steps: string[];
  href: string;
  action: string;
};

const myCases = "/incidents/mine";
const sample = "125";
const workflowHref = (demoHref: string) => isDemo ? demoHref : myCases;

const entries: FaqEntry[] = [
  { category: "접수·배정", question: "미배정 사건의 원본은 언제 열 수 있나요?",
    answer: "사건을 본인에게 배정한 후 통합 사건 상세에서 제출 증빙 원본을 확인할 수 있습니다.",
    steps: ["사건 목록에서 미배정 사건을 선택합니다.", "본인에게 배정된 상태인지 확인합니다.", "통합 사건 상세의 증빙 원본에서 필요한 파일을 엽니다."],
    href: "/incidents/unassigned", action: "미배정 사건 목록 열기" },
  { category: "접수·배정", question: "자기 배정에 실패하면 어떻게 하나요?",
    answer: "다른 담당자가 먼저 배정했는지 새로고침해 확인하세요.",
    steps: ["미배정 목록을 새로고침합니다.", "아직 미배정 상태인 사건에서 다시 시도합니다.", "실패가 반복되면 오류 상태와 사건번호를 관리자에게 전달합니다."],
    href: "/incidents/status?state=assignment", action: "자기 배정 실패 안내" },
  { category: "접수·배정", question: "환급과 자율배상은 어디서 확인하나요?",
    answer: "사건 상세에서 피해환급과 자율배상을 각각 확인합니다.",
    steps: ["내 담당 사건에서 해당 사건을 엽니다.", "사건에 신청된 절차를 확인합니다.", "환급·자율배상 심사 종합에서 절차별 상태를 확인합니다."],
    href: workflowHref(damageReviewHref(sample)), action: isDemo ? "환급·자율배상 심사 종합 열기" : "내 담당 사건 열기" },
  { category: "AI·증빙", question: "AI가 찾은 근거는 어떻게 확인하나요?",
    answer: "AI 분석 결과의 근거 항목과 연결된 원본을 함께 확인하세요.",
    steps: ["AI 분석·증빙 검토 화면을 엽니다.", "확인할 근거 항목을 선택합니다.", "원본에서 해당 내용과 분석 결과를 대조합니다."],
    href: workflowHref(analysisHref(sample)), action: isDemo ? "AI 분석·증빙 검토 열기" : "내 담당 사건 열기" },
  { category: "AI·증빙", question: "재분석에 실패하면 어떻게 하나요?",
    answer: "실패 사유를 확인한 뒤 실패한 작업을 다시 요청할 수 있습니다.",
    steps: ["AI 분석의 재분석 화면을 엽니다.", "실패한 작업과 사유를 확인합니다.", "필요하면 다시 요청하고 분석 상태를 확인합니다."],
    href: workflowHref(analysisHref(sample, "reanalysis")), action: isDemo ? "AI 재분석 화면 열기" : "내 담당 사건 열기" },
  { category: "AI·증빙", question: "대화와 원장의 시각이 다르면 어떻게 하나요?",
    answer: "증빙 대조 화면에서 두 시각과 각 출처를 함께 확인하세요.",
    steps: ["대화 캡처와 거래 원장의 날짜·시간 표기를 확인합니다.", "같은 거래인지 금액과 거래 정보를 대조합니다.", "판단 근거와 남은 불일치를 검토 기록에 남깁니다."],
    href: workflowHref(analysisHref(sample, "discrepancy")), action: isDemo ? "증빙 불일치 대조 열기" : "내 담당 사건 열기" },
  { category: "보완·심사", question: "보완 요청은 어느 절차에 적용되나요?",
    answer: "작성 화면에서 환급, 자율배상 또는 두 절차를 보완 대상으로 선택합니다.",
    steps: ["사건에 신청된 절차를 확인합니다.", "보완이 필요한 절차와 자료를 선택합니다.", "기한과 요청 내용을 확인합니다."],
    href: workflowHref(supplementHref(sample)), action: isDemo ? "보완 요청 작성 열기" : "내 담당 사건 열기" },
  { category: "보완·심사", question: "보완으로 다시 제출한 서류는 어디서 보나요?",
    answer: "보완 요청·재제출 검토에서 요청 이력과 다시 제출된 자료를 확인합니다.",
    steps: ["사건의 보완 요청 이력을 엽니다.", "해당 요청과 제출 버전을 선택합니다.", "요청 항목을 충족하는지 확인합니다."],
    href: workflowHref(supplementHref(sample, "history")), action: isDemo ? "보완 요청·재제출 검토 열기" : "내 담당 사건 열기" },
  { category: "보완·심사", question: "신청서 확정과 최종 심사는 어떻게 다른가요?",
    answer: "신청서 확정은 심사에 사용할 제출본 확인 단계입니다. 최종 심사에서 승인 또는 반려를 판단합니다.",
    steps: ["신청서 버전과 제출 자료를 확인합니다.", "심사에 사용할 신청서를 확정합니다.", "심사 근거와 계산 결과를 확인한 후 최종 결정을 작성합니다."],
    href: workflowHref(compensationApplicationHref(sample)), action: isDemo ? "자율배상 신청서 검토 열기" : "내 담당 사건 열기" },
  { category: "권한·보안", question: "업무 자료를 열 수 없을 때는 어떻게 하나요?",
    answer: "사건 배정 상태와 업무 권한을 확인하고, 추가 열람이 필요하면 관리자에게 문의하세요.",
    steps: ["사건이 본인에게 배정됐는지 확인합니다.", "열람에 필요한 자료와 기간, 업무 사유를 정리합니다.", "고객 식별정보나 증빙 원본 없이 관리자에게 문의합니다."],
    href: `${supportHref("permissions")}#contact`, action: "권한·보안 안내 열기" },
  { category: "권한·보안", question: "담당자 메모가 고객에게도 보이나요?",
    answer: "담당자 메모는 내부 업무 자료로, 배정 및 업무 권한에 따라 열람합니다.",
    steps: ["내부 메모와 고객 통지에 쓰일 내용을 구분합니다.", "고객에게 전달할 내용은 별도 통지 화면에서 확인합니다.", "자료 공유 전 식별정보가 가려졌는지 확인합니다."],
    href: supportHref("permissions"), action: "내부 자료 열람 권한 보기" },
  { category: "권한·보안", question: "자료별 보관 기준은 어디서 확인하나요?",
    answer: "자료별 보관기간 안내에서 법정 보존 기준과 내부 정책 확인 항목을 확인할 수 있습니다.",
    steps: ["보관기간 안내에서 해당 자료 유형을 찾습니다.", "법정 기준이 적용되는 자료는 원문과 적용 범위를 확인합니다.", "내부 정책에 따르는 자료는 시스템 관리자에게 확인합니다."],
    href: supportHref("retention"), action: "자료별 보관기간 안내 열기" },
];

export function Faq({ backHref }: { backHref: string }) {
  const [category, setCategory] = useState<Category>("전체");
  const [selected, setSelected] = useState(entries[0]);
  const visible = entries.filter((entry) => category === "전체" || category === entry.category);
  const question = visible.includes(selected) ? selected : visible[0];

  return <main className={`${styles.main} ${css.page} ${css.faqPage}`}>
    <header className={css.faqHero}><div><span>헬프데스크</span><h1>{supportSections.faq}</h1>
      <p>질문을 선택하면 처리 방법과 관련 업무 화면을 확인할 수 있습니다.</p></div>
      <SupportLink href={backHref} icon="back" leading>이전 화면</SupportLink>
    </header>
    <div className={css.faqFilters}><strong>업무 유형</strong>
      <div className={css.choices} role="group" aria-label="업무 유형">{categories.map((item) =>
        <button type="button" key={item} aria-pressed={item === category} onClick={() => setCategory(item)}>{item}</button>)}</div>
    </div>
    <div className={css.faqGrid}>
      <section className={`${css.panel} ${css.faqList}`}>
        <header className={css.panelHeading}><h2>질문 목록</h2><small aria-live="polite">{visible.length}건</small></header>
        <ul>{visible.map((entry) => <li key={entry.question}><button type="button" aria-pressed={entry === question}
          aria-controls="faq-answer" onClick={() => setSelected(entry)}>{entry.question}</button></li>)}</ul>
      </section>
      <article id="faq-answer" className={`${css.panel} ${css.faqAnswer}`} aria-live="polite">
        <span>{question.category}</span><h2>{question.question}</h2>
        <p className={css.answerSummary}>{question.answer}</p>
        <h3>처리 순서</h3><ol>{question.steps.map((step) => <li key={step}>{step}</li>)}</ol>
        <footer><h3>관련 업무 화면</h3><Link href={question.href} className={styles.primary}>{question.action}</Link></footer>
      </article>
    </div>
  </main>;
}
