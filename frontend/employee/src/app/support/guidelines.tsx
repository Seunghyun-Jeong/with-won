"use client";

import { useState } from "react";
import { supportSections } from "../support-routes";
import { officialForms, publicGuides, refundLaw } from "./reference-data";
import { Panel, SupportLink, SupportPage } from "./support-ui";
import css from "./support.module.css";

const materials = [
  { group: "관련 보고서", entries: [
    { title: "주간 피해구제 처리 현황", format: "Word", summary: "한 주 동안 접수한 피해구제 건의 처리 현황과 다음 주에 확인할 업무를 정리한 보고서 예시입니다.",
      contents: "주간 접수·완료·진행 건수, 보완 요청 현황, 다음 주 우선 처리 항목을 함께 정리합니다." },
    { title: "월간 자율배상 운영 보고", format: "Word", summary: "월간 자율배상 신청과 심사 결과를 정리한 보고서 예시입니다.",
      contents: "신청·처리 건수, 결정 유형별 현황, 다음 달 확인 사항을 정리합니다." },
  ] },
  { group: "교육 자료", entries: [
    { title: "신규 담당자 심사 교육", format: "PDF", summary: "신규 담당자가 사건 조회부터 심사까지 연습하는 교육 자료 예시입니다.",
      contents: "담당 배정, 제출 자료 확인, 검토 내용 기록 순으로 연습합니다." },
    { title: "이의제기 사례 교육", format: "PDF", summary: "이의제기 접수 후 제출 근거와 진행 상태를 확인하는 교육 자료 예시입니다.",
      contents: "접수 사유, 소명 자료, 보완 필요 여부와 검토 결과를 확인합니다." },
  ] },
  { group: "내부 업무지침", entries: [
    { title: "피해구제 접수·심사 지침", format: "PDF", summary: "피해구제 신청을 접수하고 담당 사건을 확인하는 업무자료 예시입니다.",
      contents: "신청 범위, 제출 서류, 심사 담당자와 보완 요청 이력을 확인합니다." },
    { title: "참고 · 책임분담 검토·이관 지침", format: "PDF", summary: "자율배상 검토와 담당 부서 이관 내용을 기록하는 업무자료 예시입니다.",
      contents: "이관 사유, 검토 범위, 전달 자료와 담당 부서를 정리합니다." },
  ] },
];

export function Guidelines() {
  const [selection, setSelection] = useState(materials[0].entries[0].title);
  const group = materials.find(({ entries }) => entries.some(({ title }) => title === selection)) ?? materials[0];
  const selected = group.entries.find(({ title }) => title === selection) ?? group.entries[0];

  return <SupportPage title={supportSections.guidelines} description="이전 보고서, 교육자료, 내부 업무지침과 금융감독원 공개자료·법정 서식을 확인합니다.">
    <Panel title="내부 업무자료" aside={<span className={css.sample}>시연용 예시</span>}>
      <div className={css.materialGrid}>{materials.map(({ group: name, entries }) =>
        <section className={css.materialGroup} key={name}>
          <h3>{name}</h3>
          {entries.map(({ title, format }) => <button type="button" key={title}
            aria-pressed={title === selection} aria-controls="material-preview" onClick={() => setSelection(title)}>
            <strong>{title}</strong><span>{format}</span><b>보기</b>
          </button>)}
        </section>)}</div>
      <article className={css.materialPreview} id="material-preview" aria-live="polite">
        <span>{group.group === "관련 보고서" ? "이전 보고서" : group.group} · {selected.format} 예시</span>
        <h3>{selected.title}</h3><p>{selected.summary}</p>
        <p><strong>핵심 내용</strong> {selected.contents}</p>
      </article>
    </Panel>
    <div className={css.guideGrid}>
      <Panel title="금융감독원 공개자료" description="자율배상 검토 시 참고할 보도자료와 절차 안내입니다.">
        <ul className={css.guideList}>{publicGuides.map(({ title, description, source, url }) =>
          <li className={css.guideRow} key={title}><div><h3>{title}</h3><p>{description}</p><small>{source}</small></div>
            <SupportLink href={url} icon="external-guide" label={`${title} 열기 (새 탭)`} external>공개자료 열기</SupportLink>
          </li>)}</ul>
      </Panel>
      <Panel title="법정 서식" description="국가법령정보센터 · 시행령 별지">
        <ul className={css.formList}>{officialForms.map(({ title, description, detail, label, url }) =>
          <li key={title}><div><h3>{title}</h3><p>{description}</p><small>{detail}</small></div>
            <SupportLink href={url} icon="external-guide" external>{label}</SupportLink>
          </li>)}</ul>
      </Panel>
    </div>
    <aside className={`${css.notice} ${css.guideNotice}`}>
      <div><span className={`${css.badge} ${css.green}`}>적용 기준</span>
        <h2>사건 시점에 적용되는 법령과 서식을 확인하세요.</h2>
        <p>피해구제 신청, 지급정지, 환급 절차는 통신사기피해환급법 원문에서 확인할 수 있습니다.</p></div>
      <SupportLink href={refundLaw} icon="external-white" primary external>법령 원문 열기</SupportLink>
    </aside>
  </SupportPage>;
}
