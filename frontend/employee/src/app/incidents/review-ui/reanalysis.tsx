"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { analysisHref, type AnalysisScreen } from "../../analysis-routes";
import styles from "../../page.module.css";
import { ActionLink, WorkspaceTitle } from "../workspace";
import { Tag } from "./review-shared";
import { saveReviewValue, useReviewValue } from "./review-session";
import css from "./review.module.css";

const scopes = ["선택 증빙", "전체 사건", "타임라인"];
const files = ["확인원_01.pdf", "통화녹음_01.mp3", "추가캡처_04.png", "통화녹음_02.mp3"];
const fileStatus = ["읽기 가능", "읽기 가능", "읽기 실패 · 흐린 이미지", "읽기 실패 · 녹음 파일 손상"];

export function Reanalysis({ incidentId }: { incidentId: string }) {
  const [scope, setScope] = useState(scopes[0]);
  const [selected, setSelected] = useState([0, 1]);
  const [status, setStatus] = useState<"failed" | "running" | "ready">("failed");
  const href = (screen: AnalysisScreen) => analysisHref(incidentId, screen);
  const edited = useReviewValue(incidentId, "edited");
  const added = useReviewValue(incidentId, "added");
  const removed = useReviewValue(incidentId, "removed");
  const editing = edited ? edited.split("\n")[0] : "";
  const addition = added ? added.split("\n")[0] : "";
  const putDecision = (value: string) => saveReviewValue(incidentId, "decision", value);

  useEffect(() => {
    if (status !== "running") return;
    const timer = setTimeout(() => setStatus("ready"), 1200);
    return () => clearTimeout(timer);
  }, [status]);

  return <main className={`${styles.main} ${css.reanalysis}`}>
    <WorkspaceTitle title="재분석과 타임라인" description="분석할 자료와 범위를 고르고, 이전 결과와 타임라인을 확인합니다.">
      <div className={css.smallActions}>
        <Link className={styles.soft} href={href("history")}>AI 분석 변경 이력</Link>
        <Link className={styles.soft} href="#analysis-timeline">타임라인으로 이동</Link>
        <ActionLink href={href("overview")}>‹ AI 자료 분석</ActionLink>
      </div>
    </WorkspaceTitle>
    <section className={`${css.reviewPanel} ${css.requestCase}`}>
      <div className={css.inlineGroup}><h2>RF-2026-0125</h2><Tag tone="green">내 담당 사건</Tag><Tag>AI 분석 완료</Tag></div>
      <dl>{[["신청자", "김○○"], ["피해금액", "2,650,000원"], ["거래", "3건"], ["접수일", "2026.11.23"], ["확인 필요", "2항목"]].map(([label, value]) => (
        <div key={label}><dt>{label}</dt><dd>{value}</dd></div>
      ))}</dl>
    </section>
    <div className={css.requestColumns}>
      <form className={css.reviewPanel} onSubmit={(event) => { event.preventDefault(); setStatus("running"); }}>
        <h2>재분석 요청</h2>
        <div className={css.smallActions}><strong>분석 범위</strong>{scopes.map((item) => <button type="button" key={item} className={css.scopeButton} aria-pressed={item === scope} onClick={() => setScope(item)}>{item}</button>)}</div>
        <section className={css.requestFiles}>
          <div className={css.rowBetween}><h3>재분석할 증빙 파일</h3><b className={css.eyebrow}>{selected.length}개 선택</b></div>
          {files.map((file, index) => <label key={file}><span>
            <input type="checkbox" disabled={index > 1 || scope !== scopes[0]} checked={selected.includes(index)}
              onChange={(event) => setSelected(event.target.checked ? [...selected, index] : selected.filter((item) => item !== index))} /> <b>{file}</b>
          </span><span>고객 증빙</span><span data-failed={index > 1 || undefined}>{fileStatus[index]}</span></label>)}
        </section>
        <div className={css.requestSubmit}><input aria-label="요청 메모" placeholder="요청 메모 · 이체 시각과 송금 요청 근거를 확인해 주세요." />
          <button className={styles.primary} disabled={status === "running" || scope === scopes[0] && selected.length === 0}>재분석 요청</button></div>
      </form>
      <section className={css.reviewPanel}>
        <h2>최근 분석 상태</h2>
        <div className={css.inlineGroup}><Tag tone={status === "failed" ? "red" : status === "ready" ? "green" : "blue"}>{status === "failed" ? "실패" : status === "ready" ? "완료" : "분석 중"}</Tag><strong>재분석 #R-005</strong></div>
        {status === "failed" && <>
          <div className={css.failure}><b>분석 실패 사유</b><p>분석 서비스 응답 시간이 초과되었습니다.</p><small>같은 증빙으로 재검토를 요청할 수 있습니다.</small></div>
          <button type="button" className={styles.primary} onClick={() => setStatus("running")}>다시 요청</button>
        </>}
        <div className={css.requestPrevious}>
          <div className={css.inlineGroup}>
            <strong>직전 결과</strong>
            <Tag tone="green">완료</Tag>
            <span>재분석 #R-004</span>
          </div>
          <p>직전 분석의 송금 시각 변경안을 검토할 수 있습니다.</p>
          <div className={css.smallActions}>
            {status === "ready" ? <Link className={styles.primary} href={href("history")} onClick={() => putDecision("변경안 승인")}>변경안 승인</Link>
              : <button type="button" className={styles.primary} disabled={status === "running"} onClick={() => setStatus("ready")}>변경안 검토 중</button>}
            <Link href={href("history")} className={styles.button} onClick={() => putDecision("제안 무시")}>제안 무시</Link>
          </div>
        </div>
      </section>
    </div>
    <section className={`${css.reviewPanel} ${css.previousEvidence}`}>
      <div><h2>직전 분석 근거</h2><p><strong>송금 시각 11:42</strong> <Tag>고객 증빙</Tag></p><p><strong>송금 시각 11:47</strong> <Tag tone="purple">은행 기록</Tag></p></div>
      <div className={css.smallActions}>
        {([["PDF 1쪽 열기 ↗", "pdf"], ["녹음 02:14 열기 ↗", "audio"], ["대화 캡처 열기 ↗", "chat"], ["이체확인증 열기 ↗", "transfer"]] as const)
          .map(([label, screen]) => <ActionLink key={screen} href={href(screen) + "?from=reanalysis"}>{label}</ActionLink>)}
      </div>
    </section>
    <section id="analysis-timeline" className={`${css.reviewPanel} ${css.reanalysisTimeline}`}>
      <div className={css.rowBetween}><h2>사건 타임라인</h2><div className={css.smallActions}>
        <Link className={styles.soft} href={href("security")}>은행 보안 기록</Link><Link className={styles.soft} href={href("timeline")}>타임라인 편집</Link></div></div>
      <table className={css.reviewTable}>
        <thead><tr><th>시각</th><th>사건 정보</th><th>출처</th><th>근거</th></tr></thead>
        <tbody>
          <tr><td>11:28</td><th>의심 전화 수신</th><td><Tag>고객 증빙</Tag></td><td><ActionLink href={href("audio") + "?from=reanalysis"}>녹음 02:14 ↗</ActionLink></td></tr>
          {editing && <tr><td>{editing.split(" · ")[0]}</td><th>{editing.split(" · ").slice(1).join(" · ")}</th><td><Tag>고객 증빙</Tag></td><td><ActionLink href={href("transfer") + "?from=reanalysis"}>이체확인증 ↗</ActionLink></td></tr>}
          {!removed && <tr><td>11:47</td><th>거래 TR-002 이체</th><td><Tag tone="purple">은행 기록</Tag></td><td>거래번호 TR-002</td></tr>}
          {addition && <tr><td>{addition.split(" · ")[0]}</td><th>{addition.split(" · ").slice(1).join(" · ")}</th><td><Tag tone="purple">은행 기록</Tag></td><td>{added.split("\n")[1]}</td></tr>}
          <tr><td>시각 불명</td><th>송금 요청 메시지 확인</th><td><Tag>고객 증빙</Tag></td><td><ActionLink href={href("pdf") + "?from=reanalysis"}>확인원 PDF 1쪽 ↗</ActionLink></td></tr>
        </tbody>
      </table>
    </section>
  </main>;
}
