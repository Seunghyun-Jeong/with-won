"use client";

import Link from "next/link";
import { useState } from "react";
import { analysisHref } from "../../analysis-routes";
import styles from "../../page.module.css";
import { ActionLink } from "../workspace";
import { ReviewIcon, Tag } from "./review-shared";
import { saveReviewValue, useReviewValue } from "./review-session";
import css from "./review.module.css";

const sources = [
  { title: "대화 캡처", file: "대화캡처_02.png", source: "OCR · 고객 제출 증빙", label: "AI · 근거 확인 가능", tone: "blue",
    caption: "고객 제출 이미지", time: "11:42", quote: "이체했다고 답변", location: "대화캡처_02.png의 11:42 메시지",
    note: "이체했다고 답변한 메시지에 11:42가 표시됐는지 확인해 주세요.", screen: "chat" },
  { title: "은행 원장", file: "거래 TR-002", source: "은행 기록 · 거래 원장", label: "AI · 확인 필요", tone: "amber",
    caption: "은행 기록", time: "11:47", quote: "거래 TR-002 처리", location: "이체확인증의 거래 시각",
    note: "거래번호와 원장의 처리 시각을 대조해 주세요.", screen: "transfer" },
  { title: "통화 녹음", file: "통화녹음_02.mp3", source: "STT · 고객 제출 증빙", label: "AI · 근거 부족", tone: "red",
    caption: "고객 제출 녹음", time: "02:14", quote: "송금 요청", location: "통화 녹음의 근거 구간",
    note: "송금 요청이 언급된 부분을 확인해 주세요.", screen: "audio" },
] as const;

const anonymousCases = [
  { id: "CASE-DEMO-07", title: "알림과 원장 시각이 달랐던 사례", type: "기관 사칭", contact: "접근 방식 기록 없음",
    flow: "송금 유도", evidence: "대화 캡처·원장 시각 차이", matches: 3,
    note: "참고 사례의 캡처에는 알림 시각이 표시됐습니다. 현재 사건도 11:42가 알림 시각인지 대화 원본에서 확인하세요." },
  { id: "CASE-DEMO-15", title: "원장 처리 시각으로 확인한 사례", type: "대출 빙자", contact: "전화 접촉",
    flow: "송금 유도", evidence: "원장 처리 시각 확인", matches: 2,
    note: "이체확인증의 거래번호와 은행 원장의 처리 시각을 확인하세요." },
  { id: "CASE-DEMO-12", title: "대화 응답 후 송금이 기록된 사례", type: "메신저 피싱", contact: "메신저 접촉",
    flow: "송금 유도", evidence: "대화 캡처·원장 시각 차이", matches: 2,
    note: "대화 응답과 원장 거래의 순서를 확인하고 거래번호를 대조하세요." },
  { id: "CASE-DEMO-18", title: "동일 수법에서 증빙이 부족한 사례", type: "기관 사칭", contact: "접근 방식 기록 없음",
    flow: "송금 유도", evidence: "원본 누락", matches: 2,
    note: "현재 사건의 원본 증빙에서 확인이 필요한 자료를 구분하세요." },
] as const;

export function ApprovalReview({ incidentId }: { incidentId: string }) {
  const [active, setActive] = useState(0);
  const [confirmed, setConfirmed] = useState<number[]>([]);
  const stored = useReviewValue(incidentId, "evidence-decisions");
  const decisions: Record<number, string> = stored ? JSON.parse(stored) : {};
  const source = sources[active];
  function decide(value: string) {
    saveReviewValue(incidentId, "evidence-decisions", JSON.stringify({ ...decisions, [active]: value }));
  }

  return <main className={`${styles.main} ${css.approval}`}>
    <header className={css.approvalHero}>
      <div><h1>AI 근거 검토·승인</h1><p>노란색 하이라이트의 출처를 확인하고, 심사에 사용할 근거를 승인하세요.</p></div>
      <div><strong>사건 RF-2026-0125</strong><p>AI 분석 R-004 · 검토 대상 3건</p><Tag>근거 승인 작업</Tag></div>
    </header>
    <div className={css.approvalColumns}>
      <section className={css.reviewPanel}>
        <h2>근거 검토 목록</h2><p>AI 검증과 직원 승인 상태를 구분합니다.</p>
        {sources.map((item, index) => <button className={css.sourceOption} key={item.title} type="button" aria-pressed={active === index} onClick={() => setActive(index)}>
          <span className={css.rowBetween}><strong>{item.title}</strong><Tag tone={index === 2 ? "red" : "amber"}>{decisions[index] ?? "직원 대기"}</Tag></span>
          <small>{item.file}</small><span className={css.inlineGroup}><small>{item.source}</small><Tag tone={item.tone}>{item.label}</Tag></span>
        </button>)}
        <section className={css.instructions}>
          <h3>검토 순서</h3><ol><li>하이라이트 출처 확인</li><li>해당 근거와 은행 기록 대조</li><li>승인 또는 보류</li></ol>
        </section>
        <p>승인은 해당 자료를 심사 근거로 채택한 상태입니다.</p>
      </section>
      <section className={css.reviewPanel}>
        <h2>{source.title}</h2><p>{source.caption} · {source.file}</p>
        <section className={css.sourcePreview}>
          <h3>AI가 표시한 구간을 원본에서 확인해 주세요</h3>
          <div className={css.rowBetween}>
            <div className={css.inlineGroup}><mark>{source.time}</mark><mark>{source.quote}</mark></div>
            <button type="button" className={styles.button} onClick={() => setConfirmed([...new Set([...confirmed, active])])}>
              {confirmed.includes(active) ? "하이라이트 확인 완료" : "하이라이트 확인"} <ReviewIcon name="locate" />
            </button>
          </div>
          <p>출처 · {source.location}</p><p>{source.note}</p>
          {confirmed.includes(active) && <Link href={analysisHref(incidentId, source.screen) + "?from=approval"} className={css.inlineLink}>원본 보기</Link>}
        </section>
        <div className={css.rowBetween}><h3 className={css.inlineGroup}><ReviewIcon name="spark" />참고 · 유사 사례</h3><Tag tone="purple">검색 완료 · 예시 2건</Tag></div>
        <p>원본에서 이체 응답 메시지와 옆에 표시된 시각을 확인하세요.</p>
        <div className={css.casePair}>
          {[anonymousCases[0], anonymousCases[2]].map((item, index) => <article className={css.dialogPanel} key={item.id}>
            <b>{item.id}</b><h3>{item.title}</h3>
            <p>{index === 0 ? "공통점 · 캡처와 원장의 표시 시각이 다름" : "공통점 · 이체 응답과 원장 처리 시각이 다름"}</p>
            <p>{index === 0 ? "차이점 · 예시에서는 알림 시각으로 확인됨" : "차이점 · 예시에서는 거래번호 대조 완료"}</p>
          </article>)}
        </div>
        <section className={css.approvalDecision}>
          <div className={css.inlineGroup}><h3>담당자 판단</h3><p>출처에 표시된 시각입니다. 원장의 실제 송금 처리 시각은 별도로 대조합니다.</p></div>
          <p aria-live="polite">{decisions[active] ?? "하이라이트 출처 확인 후 승인할 수 있습니다."}</p>
          <div className={css.rowBetween}><p>채택할 근거 · {active === 0 ? "대화에 표시된 시각과 문구" : source.quote}</p>
            <div className={css.smallActions}><button type="button" className={styles.button} onClick={() => decide("직원 보류")}>보류</button>
              <button type="button" className={styles.primary} disabled={!confirmed.includes(active)} onClick={() => decide("직원 승인")}>근거 승인</button></div>
          </div>
        </section>
      </section>
    </div>
    <footer className={css.approvalFooter}>
      <p className={css.inlineGroup}><ReviewIcon name="info" />유사사례를 참고하되, 현재 사건의 원본 증빙을 기준으로 판단하세요.</p>
      <div className={css.smallActions}>
        <Link className={styles.button} href={analysisHref(incidentId, "similar")}>참고 · 유사 사례 <ReviewIcon name="arrow" /></Link>
        <Link className={styles.button} href={analysisHref(incidentId)}>AI 자료 분석 열기 <ReviewIcon name="arrow" /></Link>
      </div>
    </footer>
  </main>;
}

const comparisonLabels = ["사건 유형", "접근 방식", "거래 경위", "증빙 상태"] as const;
const currentValues = ["기관 사칭", "전화 접촉", "송금 유도", "대화 캡처·원장 시각 차이"] as const;
const caseTypes = ["전체", "기관 사칭", "대출 빙자", "메신저 피싱"] as const;

export function SimilarCases({ incidentId }: { incidentId: string }) {
  const [filter, setFilter] = useState<string>("전체");
  const [selection, setSelection] = useState<string>(anonymousCases[0].id);
  const results = anonymousCases.filter((item) => filter === "전체" || item.type === filter);
  const selected = results.find((item) => item.id === selection) ?? results[0];
  const compared = [selected.type, selected.contact, selected.flow, selected.evidence];

  return <main className={`${styles.main} ${css.similar}`}>
    <header className={css.rowBetween}>
      <div><h1>유사사례 검색·비교</h1><p>비교할 사례를 선택하면 현재 사건과 항목별로 대조할 수 있습니다.</p></div>
      <ActionLink href={analysisHref(incidentId, "approval")}>‹ 이전 화면으로</ActionLink>
    </header>
    <section className={css.similarTimes}>
      <div><b>현재 사건 · RF-2026-0144</b><h2>송금 시각 불일치</h2></div>
      <div><p>대화 캡처 표시 시각</p><h2>11:42</h2></div>
      <div><p>은행 원장 처리 시각</p><h2>11:47</h2></div>
    </section>
    <div className={css.filterBar}>
      <strong>사례 유형</strong>
      <div>{caseTypes.map((type) => <button className={styles.button} key={type} type="button" aria-pressed={filter === type} onClick={() => setFilter(type)}>{type}</button>)}</div>
      <small>익명 사례 예시</small>
    </div>
    <div className={css.similarColumns}>
      <section className={css.reviewPanel}>
        <div className={css.rowBetween}><h2>유사사례 목록</h2><p>{results.length}건</p></div>
        {results.map((item) => <button type="button" className={css.similarOption} key={item.id} aria-pressed={selected.id === item.id} onClick={() => setSelection(item.id)}>
          <span className={css.rowBetween}><b>{item.id}</b><b>{item.matches} / 4 일치</b></span>
          <strong>{item.title}</strong><small>{item.type} · {item.id === "CASE-DEMO-15" ? "전화 접촉" : item.flow} · {item.id === "CASE-DEMO-18" ? "원본 누락" : "시각 불일치"}</small>
        </button>)}
      </section>
      <section className={css.reviewPanel}>
        <header className={css.rowBetween}><div><b className={css.eyebrow}>선택 사례 대조</b><h2>{selected.title}</h2></div><div><p>{selected.id}</p><b className={css.eyebrow}>4개 중 {selected.matches}개 일치</b></div></header>
        <table className={css.reviewTable}><thead><tr>{["비교 항목", "현재 사건", "선택 사례", "비교 결과"].map((label) => <th key={label}>{label}</th>)}</tr></thead>
          <tbody>{comparisonLabels.map((label, index) => <tr key={label}>
            <th>{label}</th><td>{currentValues[index]}</td><td>{compared[index]}</td>
            <td><Tag tone={currentValues[index] === compared[index] ? "green" : "neutral"}>{currentValues[index] === compared[index] ? "일치" : "확인 필요"}</Tag></td>
          </tr>)}</tbody>
        </table>
        <aside className={css.similarNote}><h3>현재 사건에서 확인할 점</h3><p>{selected.note}</p></aside>
        <p>유사사례는 비교에 참고하세요. 심사 근거는 현재 사건의 원본 증빙과 은행 원장에서 확인하세요.</p>
      </section>
    </div>
  </main>;
}
