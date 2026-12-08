"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { caseReviewHref, completedAccessRequestHref, dailyWorkHref } from "../../case-review-routes";
import { demoRowsForView, useDemoAssignedIds } from "../../demo-assignments";
import { demoIncidents } from "../../incident-data";
import { Pill } from "../../incident-list";
import { IncidentListPanel, IncidentSummaryCards } from "../../incident-navigation";
import styles from "../../page.module.css";
import { ActionLink } from "../workspace";
import { useCaseOutcome } from "./case-state";
import { completedCases } from "./completed-cases-data";
import css from "./case-review.module.css";

const blank = { keyword: "", type: "", outcome: "", start: "", end: "" };

export function CompletedList() {
  const outcome = useCaseOutcome("125");
  const demoAssignedIds = useDemoAssignedIds();
  const sample = demoIncidents.mine.find(({ id }) => id === "125");
  const [filters, setFilters] = useState(blank);
  const [sort, setSort] = useState("deadline");
  const [dateError, setDateError] = useState(false);
  const available = outcome.closed && sample ? [...completedCases, {
    ...sample, refund: outcome.refund, compensation: outcome.compensation, canViewReport: true,
  }] : completedCases;
  const rows = available.filter((row) => row.number.toLowerCase().includes(filters.keyword) &&
    (!filters.type || filters.type === row.type) &&
    (!filters.outcome || [row.refund, row.compensation].includes(filters.outcome)) &&
    (!filters.start || row.received >= filters.start) &&
    (!filters.end || row.received <= filters.end))
    .sort((left, right) => sort === "deadline" ? left.deadline.localeCompare(right.deadline) : right.received.localeCompare(left.received));

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const next = {
      keyword: String(data.get("keyword") ?? "").trim().toLowerCase(),
      type: String(data.get("type") ?? ""), outcome: String(data.get("outcome") ?? ""),
      start: String(data.get("start") ?? ""), end: String(data.get("end") ?? ""),
    };
    const invalid = !!(next.start && next.end && next.start > next.end);
    setDateError(invalid);
    if (!invalid) setFilters(next);
  }
  const shortDate = (date: string) => date.slice(5).replace("-", ".");

  return <main className={`${styles.main} ${styles.listPage} ${css.completed}`}>
    <header className={styles.introRow}>
      <div><h1>처리 완료 사건 조회</h1><p>접수된 사건만 표시 · 미배정 사건은 선점 후 원본 열람 가능</p></div>
      <div className={styles.actions}><ActionLink href={caseReviewHref(outcome.closed ? "125" : "97", "history")}>완료 사건 이력</ActionLink>
        <ActionLink href={dailyWorkHref}>일일 업무 현황</ActionLink></div>
    </header>
    <IncidentSummaryCards view="completed" counts={{
      all: demoRowsForView("all", demoAssignedIds).length,
      mine: demoRowsForView("mine", demoAssignedIds).length,
      unassigned: demoRowsForView("unassigned", demoAssignedIds).length,
      completed: available.length,
    }} />
    <form className={styles.searchBar} onSubmit={search} onReset={() => { setFilters(blank); setDateError(false); }}>
      <input aria-label="사건번호" name="keyword" placeholder="⌕ 사건번호 검색" />
      <select name="type" aria-label="사건 유형"><option value="">사건 유형 전체</option>
        <option>기관 사칭</option><option>대출 빙자</option><option>메신저 피싱</option></select>
      <select name="outcome" aria-label="결과 상태"><option value="">상태 전체</option>
        <option>제출 완료</option><option>지급 완료</option><option>반려</option><option>신청 없음</option></select>
      <details className={styles.dateFilter}><summary>접수일: {filters.start || filters.end ? "기간 적용" : "전체 기간"}</summary>
        <div><label>시작일<input name="start" type="date" /></label><label>종료일<input name="end" type="date" /></label></div>
      </details>
      <button className={styles.primary} type="submit">검색</button><button className={styles.button} type="reset">초기화</button>
      {dateError && <p role="alert">종료일은 시작일과 같거나 이후여야 합니다.</p>}
    </form>
    <IncidentListPanel view="completed" sort={sort} onSortChange={setSort} statusColumns={["환급", "자율배상"]}
      emptyMessage={rows.length ? undefined : "표시할 사건이 없습니다."}>
      {rows.map((row) => (
        <tr key={row.id} className={row.refund === "반려" && row.compensation === "반려" ? css.rejectedRow : undefined}>
          <th scope="row">{row.number}</th><td>{row.type}</td><td>{shortDate(row.received)}</td>
          <td>{shortDate(row.deadline)}</td><td>{row.amount}</td>
          <td><span data-status={row.refund} className={css.outcomePill}><Pill value={row.refund} /></span></td>
          <td><span data-status={row.compensation} className={css.outcomePill}><Pill value={row.compensation} /></span></td>
          <td>{row.canViewReport ? <Link className={styles.primary} href={caseReviewHref(row.id, "outcome")}>처리 결과 보기</Link> :
            <Link className={styles.button} href={completedAccessRequestHref(row.id)}>열람 권한 요청</Link>}</td>
        </tr>
      ))}
    </IncidentListPanel>
  </main>;
}
