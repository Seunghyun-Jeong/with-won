"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useMemo, useState, type FormEvent } from "react";
import { completedCasesHref } from "./case-review-routes";
import { demoIncidents, fromEmployeeIncident, type EmployeeIncidentListResponse, type Incident, type IncidentView } from "./incident-data";
import { EmployeeApiError, employeeRequest, isDemo, listEmployeeIncidents } from "./employee-service";
import { useReviewValue, saveReviewValue } from "./incidents/review-ui/review-session";
import { MoreActions, TextLink } from "./incidents/workspace";
import styles from "./page.module.css";

const tabs = [
  ["전체 사건", "/", "all"],
  ["담당 사건", "/incidents/mine", "mine"],
  ["미배정 사건", "/incidents/unassigned", "unassigned"],
  ["처리 완료", completedCasesHref, ""],
] as const;
const titles = { all: "전체 사건 조회", mine: "내 담당 사건 조회", unassigned: "미배정 사건 조회·담당 배정" };
const summary = ["부서 접수", "담당 사건", "미배정 사건", "처리 완료"];
const types = ["기관 사칭", "대출 빙자", "메신저 피싱"];
const formatDate = (value: string) => value ? value.slice(5, 10).replace("-", ".") : "—";
const initialFilters = { keyword: "", type: "", status: "", start: "", end: "" };
function readFilters(saved: string): typeof initialFilters {
  try { return saved ? { ...initialFilters, ...JSON.parse(saved) } : initialFilters; }
  catch { return initialFilters; }
}

export function Pill({ value }: { value?: string }) {
  if (!value) return <>—</>;
  const tone = /완료|일치/.test(value) && !value.includes("불일치") && value !== "접수 완료" ? "green"
    : /실패|초과/.test(value) ? "red" : value === "D-3" ? "amber"
      : /생성 중|보완 대기|D-\d/.test(value) ? "blue" : /요청|마감|필요|불일치/.test(value) ? "amber" : "gray";
  return <span className={styles.pill} data-tone={tone}>{value}</span>;
}

export default function IncidentList({ view }: { view: IncidentView }) {
  const router = useRouter();
  const storedFilters = useReviewValue("incident-list", view);
  const filters = useMemo(() => readFilters(storedFilters), [storedFilters]);
  const sort = useReviewValue("incident-list", `${view}.sort`) || (view === "all" ? "recent" : "deadline");
  const [remote, setRemote] = useState<{ rows: Incident[]; data: EmployeeIncidentListResponse }>();
  const [assigning, setAssigning] = useState<string>();
  const [dateError, setDateError] = useState(false);
  const selectedTab = tabs.find(([, , key]) => key === view)?.[0];

  useEffect(() => {
    if (isDemo) return;
    const controller = new AbortController();
    const query = new URLSearchParams();
    if (filters.keyword) query.set("keyword", filters.keyword);
    if (filters.status) query.set("status", filters.status);
    if (filters.start) query.set("startDate", filters.start + "T00:00:00");
    if (filters.end) query.set("endDate", filters.end + "T23:59:59");
    if (view !== "all") query.set("assignmentStatus", view === "mine" ? "ASSIGNED" : "UNASSIGNED");
    listEmployeeIncidents(query, controller.signal)
      .then((data) => {
        if (!controller.signal.aborted) setRemote({ rows: data.content.map(fromEmployeeIncident), data });
      })
      .catch((error: unknown) => {
        if (!controller.signal.aborted) router.push(`/incidents/status?state=${error instanceof EmployeeApiError && error.status === 401 ? "session" : "error"}`);
      });
    return () => controller.abort();
  }, [filters, router, view]);

  const ownerId = remote?.data.employeeProfile.employeeId;
  const rows = (isDemo ? demoIncidents[view] : remote?.rows ?? [])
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
    ? [128, 18, 7, view === "all" ? 7 : 4]
    : [
      remote && Object.values(counts).reduce((total, count) => total + count, 0),
      view === "mine" && remote && !Object.values(filters).some(Boolean) ? rows.length : undefined,
      remote?.data.unassignedCount,
      remote && (counts.CLOSED ?? 0),
    ];

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const next = {
      keyword: String(data.get("keyword") ?? "").trim(), type: String(data.get("type") ?? ""),
      status: String(data.get("status")), start: String(data.get("start")), end: String(data.get("end")),
    };
    setDateError(Boolean(next.start && next.end && next.start > next.end));
    if (!next.start || !next.end || next.start <= next.end) saveReviewValue("incident-list", view, JSON.stringify(next));
  }

  async function assign(row: Incident) {
    if (isDemo) {
      router.push(`/incidents/status?state=assignment&case=${row.number}`);
      return;
    }
    setAssigning(row.id);
    try {
      await employeeRequest(`employee/incidents/${encodeURIComponent(row.id)}/assign`, { method: "POST" });
      router.push(`/incidents/${encodeURIComponent(row.id)}`);
    } catch (error) {
      router.push(`/incidents/status?state=${error instanceof EmployeeApiError && error.status === 401 ? "session" : "assignment"}&case=${encodeURIComponent(row.number)}`);
    } finally {
      setAssigning(undefined);
    }
  }

  return (
    <main className={`${styles.main} ${styles.listPage}`}>
      <div className={styles.introRow}>
        <div>
          <h1>{titles[view]}</h1>
          <p>접수된 사건만 표시 · 미배정 사건은 선점 후 원본 열람 가능</p>
          <p>환급 서류 · 지급정지일 기준 3영업일 → 미제출 시 추가 14일</p>
        </div>
        {view === "all" && (
          <div className={styles.introActions}>
            <Link className={styles.primary} href="/incidents/emergency">긴급 접수·지급정지</Link>
            <TextLink href="/incidents/deadlines">환급 제출 기한 임박순</TextLink>
          </div>
        )}
      </div>
      <section className={styles.summaryCards} aria-label="사건 요약">
        {summary.map((label, index) => {
          const value = typeof values[index] === "number" ? `${values[index]}건` : "—";
          if (view === "all" && label === "처리 완료") {
            return (
              <Link key={label} href={completedCasesHref} className={styles.summaryCard} aria-label="처리 완료 목록 보기">
                <div className={styles.summaryCardHeading}>
                  <p>{label}</p>
                  <span>목록 보기</span>
                </div>
                <strong>{value}</strong>
              </Link>
            );
          }
          return <div key={label} className={styles.summaryCard}><p>{label}</p><strong>{value}</strong></div>;
        })}
      </section>
      <form key={storedFilters} className={styles.searchBar} onSubmit={search} onReset={() => {
        saveReviewValue("incident-list", view, ""); setDateError(false);
      }}>
        <input aria-label="사건번호 / 신청자(마스킹) 검색" name="keyword" type="search" defaultValue={filters.keyword} placeholder="사건번호 / 신청자(마스킹) 검색" />
        <select aria-label="상태" name="status" defaultValue={filters.status}>
          <option value="">상태 전체</option><option value="RECEIVED">접수</option><option value="IN_REVIEW">검토중</option><option value="CLOSED">종결</option>
        </select>
        <MoreActions label="상세 필터">
          <select aria-label="사건 유형" name="type" disabled={!isDemo} defaultValue={filters.type}>
            <option value="">사건 유형 전체</option>
            {types.map((type) => <option key={type}>{type}</option>)}
          </select>
          <label>접수 시작일 <input name="start" type="date" defaultValue={filters.start} /></label>
          <label>접수 종료일 <input name="end" type="date" defaultValue={filters.end} /></label>
        </MoreActions>
        <button type="submit" className={styles.primary}>검색</button>
        <button type="reset" className={styles.button}>초기화</button>
        {dateError && <p role="alert">시작일이 종료일보다 늦을 수 없습니다.</p>}
      </form>
      <section aria-labelledby="case-list-title" className={styles.listSection}>
        <nav className={styles.caseTabs} aria-label="사건 목록">
          {tabs.map(([label, href, key]) => <Link href={href} key={href} aria-current={key === view ? "page" : undefined}>{label}</Link>)}
        </nav>
        <div className={styles.casePanel}>
          <header className={styles.caseListHeader}>
            <div><h2 id="case-list-title">{selectedTab}</h2><p>내부 권한에 따라 비공개 항목은 마스킹됩니다.</p></div>
            <label className={styles.sortControl}>
              <select aria-label="사건 정렬" value={sort} onChange={(event) => saveReviewValue("incident-list", `${view}.sort`, event.target.value)}>
                <option value="recent">최신순</option><option value="deadline">마감일 순</option>
              </select>
              <span aria-hidden="true">▾</span>
            </label>
          </header>
          <div className={styles.tableFrame} data-demo={isDemo && rows.length === 6 ? "" : undefined}>
            <table className={styles.incidentTable} data-view={view}>
              <colgroup>{Array.from({ length: view === "unassigned" ? 7 : 8 }, (_, index) => <col key={index} />)}</colgroup>
              <thead><tr>
                <th>사건번호</th><th>사건 유형</th><th>접수일</th><th>마감일</th><th>피해금액</th>
                {view === "mine" ? <><th>환급</th><th>자율배상</th></> : <th>AI 분석 상태</th>}
                {view === "all" && <th>담당자</th>}<th>조치</th>
              </tr></thead>
              <tbody>
                {rows.map((row) => {
                  const canOpen = view === "mine" || (isDemo ? row.assignee === "김다은" : ownerId !== undefined && row.assigneeId === ownerId);
                  const detail = `/incidents/${encodeURIComponent(row.id)}`;
                  return (
                  <tr key={row.id} data-review={view === "mine" && row.id === "114"}>
                    <td>{canOpen ? <TextLink href={detail}>{row.number}</TextLink> : row.number}</td><td>{row.type || "—"}</td><td>{formatDate(row.received)}</td>
                    <td className={styles.deadlineCell}>{formatDate(row.deadline)} {row.badge && <Pill value={row.badge} />}</td>
                    <td>{row.amount}</td>
                    {view === "mine" ? <><td><Pill value={row.refund} /></td><td><Pill value={row.compensation} /></td></> : <td><Pill value={row.analysis} /></td>}
                    {view === "all" && <td><strong>{row.assignee ?? "미배정"}</strong></td>}
                    <td>{canOpen
                      ? row.id === "114" ? <Pill value="반려 검토" /> : <span>조회 가능</span>
                      : row.assignee
                        ? <Link className={styles.button} href={`/incidents/status?state=access&case=${encodeURIComponent(row.number)}`}>열람 권한 요청</Link>
                        : <button className={styles.primary} type="button" disabled={Boolean(assigning)} onClick={() => void assign(row)}>담당하기</button>}
                    </td>
                  </tr>
                ); })}
                {!rows.length && <tr><td colSpan={view === "unassigned" ? 7 : 8}>{remote || isDemo ? "표시할 사건이 없습니다." : "처리 중"}</td></tr>}
              </tbody>
            </table>
          </div>
          <p className={styles.privacyNotice}>※ 「개인정보 보호법」 제18조 및 제59조에 따라 고객정보의 목적 외 이용, 무단 제공 및 누설을 금합니다.</p>
        </div>
      </section>
    </main>
  );
}
