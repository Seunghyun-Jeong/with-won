"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useMemo, useState, type FormEvent } from "react";
import { demoRowsForView, useDemoAssignedIds } from "./demo-assignments";
import { fromEmployeeIncident, type EmployeeIncidentListResponse, type Incident, type IncidentView } from "./incident-data";
import { IncidentListPanel, IncidentSummaryCards } from "./incident-navigation";
import { EmployeeApiError, assignEmployeeIncident, countAssignedToEmployee, countMyEmployeeIncidents, isDemo, listEmployeeIncidents } from "./employee-service";
import { useReviewValue, saveReviewValue } from "./incidents/review-ui/review-session";
import { TextLink } from "./incidents/workspace";
import styles from "./page.module.css";

const titles = { all: "전체 사건 조회", mine: "내 담당 사건 조회", unassigned: "미배정 사건 조회·담당 배정", completed: "처리 완료 사건 조회" };
const closedStatus = "CLOSED";
const types = ["기관 사칭", "대출 빙자", "메신저 피싱"];
const formatDate = (value: string) => value ? value.slice(5, 10).replace("-", ".") : "—";
const initialFilters = { keyword: "", type: "", status: "", start: "", end: "" };
function readFilters(saved: string): typeof initialFilters {
  try { return saved ? { ...initialFilters, ...JSON.parse(saved) } : initialFilters; }
  catch { return initialFilters; }
}

export function Pill({ value }: { value?: string }) {
  if (!value) return <>—</>;
  const deadlineWarning = /^D-[0-3]$/i.test(value) || value === "오늘 마감";
  const deadlineOverdue = /^D\+[0-3]$/i.test(value);
  const tone = /완료|일치/.test(value) && !value.includes("불일치") && value !== "접수 완료" ? "green"
    : deadlineWarning || deadlineOverdue || /실패|초과/.test(value) ? "red"
      : /생성 중|보완 대기|D-\d/.test(value) ? "blue" : /요청|마감|필요|불일치/.test(value) ? "amber" : "gray";
  return <span className={styles.pill} data-tone={tone}>
    {deadlineWarning && <><span role="img" aria-label="마감 임박">⚠︎</span>{" "}</>}
    {value}
  </span>;
}

export default function IncidentList({ view }: { view: IncidentView | "completed" }) {
  const router = useRouter();
  const storedFilters = useReviewValue("incident-list", view);
  const filters = useMemo(() => readFilters(storedFilters), [storedFilters]);
  const sort = useReviewValue("incident-list", `${view}.sort`) || (view === "all" ? "recent" : "deadline");
  const [remote, setRemote] = useState<{ rows: Incident[]; data: EmployeeIncidentListResponse }>();
  const [myIncidentCount, setMyIncidentCount] = useState<number>();
  const [assigning, setAssigning] = useState<string>();
  const [dateError, setDateError] = useState(false);
  const demoAssignedIds = useDemoAssignedIds();
  const dateLabel = filters.start || filters.end ? `${filters.start || "—"} ~ ${filters.end || "—"}` : "접수일: 전체 기간";
  const canCountMineFromList = (view === "all" || view === "mine") && !Object.values(filters).some(Boolean);
  const showAssignee = view === "all" || view === "completed";
  const statusColumns = view === "mine" ? ["환급", "자율배상"]
    : showAssignee ? ["AI 분석 상태", "담당자"] : ["AI 분석 상태"];

  useEffect(() => {
    if (isDemo) return;
    const controller = new AbortController();
    const query = new URLSearchParams();
    if (filters.keyword) query.set("keyword", filters.keyword);
    const status = view === "completed" ? closedStatus : filters.status;
    if (status) query.set("status", status);
    if (filters.start) query.set("startDate", filters.start + "T00:00:00");
    if (filters.end) query.set("endDate", filters.end + "T23:59:59");
    if (view === "mine") query.set("assignmentStatus", "ASSIGNED");
    if (view === "unassigned") query.set("assignmentStatus", "UNASSIGNED");
    listEmployeeIncidents(query, controller.signal)
      .then((data) => {
        if (controller.signal.aborted) return;
        setRemote({ rows: data.content.map(fromEmployeeIncident), data });
        if (canCountMineFromList) setMyIncidentCount(countAssignedToEmployee(data));
      })
      .catch((error: unknown) => {
        if (!controller.signal.aborted) router.push(`/incidents/status?state=${error instanceof EmployeeApiError && error.status === 401 ? "session" : "error"}`);
      });
    return () => controller.abort();
  }, [canCountMineFromList, filters, router, view]);

  useEffect(() => {
    if (isDemo || canCountMineFromList) return;
    const controller = new AbortController();
    countMyEmployeeIncidents(controller.signal)
      .then((count) => {
        if (!controller.signal.aborted) setMyIncidentCount(count);
      })
      .catch(() => {
        // Keep the current count if only the summary request fails.
      });
    return () => controller.abort();
  }, [canCountMineFromList, view]);

  const ownerId = remote?.data.employeeProfile.employeeId;
  const rows = (isDemo && view !== "completed" ? demoRowsForView(view, demoAssignedIds) : remote?.rows ?? [])
    .filter((row) =>
      (isDemo || view !== "mine" || row.assigneeId === ownerId) &&
      (!filters.type || row.type === filters.type || !isDemo && !row.type) &&
      (!filters.keyword || !isDemo || row.number.toLowerCase().includes(filters.keyword.toLowerCase())) &&
      (!filters.status || !isDemo || (row.status ?? (row.assignee ? "IN_REVIEW" : "RECEIVED")) === filters.status) &&
      (!filters.start || !isDemo || row.received >= filters.start) &&
      (!filters.end || !isDemo || row.received <= filters.end))
    .sort((left, right) => sort === "recent"
      ? right.received.localeCompare(left.received)
      : (left.deadline || "9999").localeCompare(right.deadline || "9999"));

  const counts = remote?.data.countsByStatus ?? {};
  const values = isDemo
    ? {
      all: demoRowsForView("all", demoAssignedIds).length,
      mine: demoRowsForView("mine", demoAssignedIds).length,
      unassigned: demoRowsForView("unassigned", demoAssignedIds).length,
      completed: view === "all" ? 7 : 4,
    }
    : {
      all: remote && Object.values(counts).reduce((total, count) => total + count, 0),
      mine: myIncidentCount,
      unassigned: remote?.data.unassignedCount,
      completed: remote && (counts[closedStatus] ?? 0),
    };

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const next = {
      keyword: String(data.get("keyword") ?? "").trim(), type: String(data.get("type") ?? ""),
      status: String(data.get("status") ?? ""), start: String(data.get("start")), end: String(data.get("end")),
    };
    setDateError(Boolean(next.start && next.end && next.start > next.end));
    if (!next.start || !next.end || next.start <= next.end) saveReviewValue("incident-list", view, JSON.stringify(next));
  }

  async function assign(row: Incident) {
    function goToStatus(state: string) {
      const params = new URLSearchParams({ state, case: row.number, incidentId: row.id });
      router.push(`/incidents/status?${params}`);
    }
    if (isDemo) {
      goToStatus("assign");
      return;
    }
    setAssigning(row.id);
    try {
      await assignEmployeeIncident(row.id);
      router.push(`/incidents/${encodeURIComponent(row.id)}`);
    } catch (error) {
      const status = error instanceof EmployeeApiError ? error.status : 0;
      goToStatus(status === 401 ? "session" : status === 403 ? "access" : "assignment");
    } finally {
      setAssigning(undefined);
    }
  }

  return (
    <main className={`${styles.main} ${styles.listPage}`} data-view={view}>
      <div className={styles.introRow}>
        <div>
          <h1>{titles[view]}</h1>
          <p>접수된 사건만 표시 · 미배정 사건은 선점 후 원본 열람 가능</p>
          <p>환급 서류 · 지급정지일 기준 3영업일 → 미제출 시 추가 14일</p>
        </div>
        {view === "all" && (
          <div className={styles.introActions}>
            <Link className={styles.button} href="/incidents/deadlines">환급 제출 기한 임박순</Link>
          </div>
        )}
      </div>
      <IncidentSummaryCards view={view} counts={values} />
      <form key={storedFilters} className={styles.searchBar} onSubmit={search} onReset={() => {
        saveReviewValue("incident-list", view, ""); setDateError(false);
      }}>
        <input aria-label="사건번호 / 신청자(마스킹) 검색" name="keyword" type="search" defaultValue={filters.keyword} placeholder="사건번호 / 신청자(마스킹) 검색" />
        <select aria-label="사건 유형" name="type" disabled={!isDemo} defaultValue={filters.type}>
          <option value="">사건 유형 전체</option>
          {types.map((type) => <option key={type}>{type}</option>)}
        </select>
        <select aria-label="상태" name="status" disabled={view === "completed"} defaultValue={view === "completed" ? closedStatus : filters.status}>
          <option value="">상태 전체</option><option value="RECEIVED">접수</option><option value="IN_REVIEW">검토중</option><option value={closedStatus}>종결</option>
        </select>
        <details className={styles.dateFilter}>
          <summary title={dateLabel}><span>{dateLabel}</span></summary>
          <div>
            <label>접수 시작일 <input name="start" type="date" defaultValue={filters.start} /></label>
            <label>접수 종료일 <input name="end" type="date" defaultValue={filters.end} /></label>
          </div>
        </details>
        <button type="submit" className={styles.primary}>검색</button>
        <button type="reset" className={styles.button}>초기화</button>
        {dateError && <p role="alert">시작일이 종료일보다 늦을 수 없습니다.</p>}
      </form>
      <IncidentListPanel view={view} sort={sort} statusColumns={statusColumns}
        onSortChange={(value) => saveReviewValue("incident-list", `${view}.sort`, value)}
        emptyMessage={!rows.length ? remote || isDemo ? "표시할 사건이 없습니다." : "처리 중" : undefined}>
        {rows.map((row) => {
          const canOpen = view === "mine" || (isDemo ? row.assignee === "김다은" : ownerId !== undefined && row.assigneeId === ownerId);
          const detail = `/incidents/${encodeURIComponent(row.id)}`;
          let deadlineBadge = row.badge;
          if (view === "mine") {
            if (deadlineBadge === "오늘 마감") deadlineBadge = "D-0";
            if (deadlineBadge === "0일 초과") deadlineBadge = "D+0";
            deadlineBadge = deadlineBadge?.replace(/^([1-3])일 초과$/, "D+$1");
          }
          return (
            <tr key={row.id} data-review={view === "mine" && row.id === "114"}>
              <th scope="row">{canOpen ? <TextLink href={detail}>{row.number}</TextLink> : row.number}</th>
              <td>{row.type || "—"}</td><td>{formatDate(row.received)}</td>
              <td className={styles.deadlineCell}>{formatDate(row.deadline)} {deadlineBadge && <Pill value={deadlineBadge} />}</td>
              <td>{row.amount}</td>
              {view === "mine" ? <><td><Pill value={row.refund} /></td><td><Pill value={row.compensation} /></td></> : <td><Pill value={row.analysis} /></td>}
              {showAssignee && <td><strong>{row.assignee ?? "미배정"}</strong></td>}
              <td>{canOpen
                ? isDemo && row.id === "114"
                  ? <span className={`${styles.button} ${styles.rejectionReview}`}>반려 검토</span>
                  : <Link className={styles.button} href={detail}>상세보기</Link>
                : row.assignee
                  ? <Link className={styles.button} href={`${detail}/access-request?case=${encodeURIComponent(row.number)}`}>열람 권한 요청</Link>
                  : view === "completed" ? "—" : <button className={styles.primary} type="button" disabled={Boolean(assigning)} onClick={() => void assign(row)}>담당하기</button>}
              </td>
            </tr>
          );
        })}
      </IncidentListPanel>
    </main>
  );
}
