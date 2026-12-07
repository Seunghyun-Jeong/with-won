"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState, type FormEvent } from "react";
import { assignEmployeeIncident, EmployeeApiError, errorState, listEmployeeIncidents } from "../../employee-service";
import type { EmployeeIncidentListItem, EmployeeIncidentListResponse } from "../../incident-data";
import { dashboardTabHref, dashboardTabs, parseDashboardTab, type DashboardTab } from "./dashboard-tabs";
import css from "./dashboard.module.css";

const analysisBadges: Record<string, { label: string; tone: string }> = {
  DONE: { label: "완료", tone: "green" }, RUNNING: { label: "분석 중", tone: "amber" },
  PENDING: { label: "대기", tone: "gray" }, FAILED: { label: "실패", tone: "red" },
};
const procedureLabels: Record<string, string> = { REFUND: "환급", COMPENSATION: "자율배상" };

type Filters = { keyword: string; analysis: string; applicationType: string };
const emptyFilters: Filters = { keyword: "", analysis: "", applicationType: "" };

function procedureOf(item: EmployeeIncidentListItem) {
  const types = ["REFUND", "COMPENSATION"].filter((type) => item.applications.some((app) => app.applicationType === type));
  return types.length ? types.map((type) => procedureLabels[type]).join("·") : "—";
}

// 보완 기한은 고객이 아직 답하지 않은 보완 요청 중 가장 이른 기한이다(EMP-02 deadline).
function deadlineBadge(deadline: string | null) {
  if (!deadline) return undefined;
  const today = new Date();
  const start = Date.UTC(today.getFullYear(), today.getMonth(), today.getDate());
  const [y, m, d] = deadline.slice(0, 10).split("-").map(Number);
  const days = Math.round((Date.UTC(y, m - 1, d) - start) / 86_400_000);
  const label = days >= 0 ? `D-${days}` : `D+${-days}`;
  const tone = days <= 1 ? "red" : days <= 3 ? "amber" : "gray";
  return { label, tone };
}

function queryFor(tab: DashboardTab, filters: Filters) {
  const query = new URLSearchParams();
  if (filters.keyword) query.set("keyword", filters.keyword);
  if (filters.applicationType) query.set("applicationType", filters.applicationType);
  if (tab === "mine") query.set("assignmentStatus", "ASSIGNED");
  if (tab === "unassigned") query.set("assignmentStatus", "UNASSIGNED");
  return query;
}

export function IncidentDashboard() {
  const router = useRouter();
  const tab = parseDashboardTab(useSearchParams().get("tab"));
  const [filters, setFilters] = useState<Filters>(emptyFilters);
  const [data, setData] = useState<EmployeeIncidentListResponse>();
  const [loadError, setLoadError] = useState("");
  const [assigning, setAssigning] = useState<number>();
  const [notice, setNotice] = useState("");
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    listEmployeeIncidents(queryFor(tab, filters), controller.signal)
      .then((result) => { setData(result); setLoadError(""); })
      .catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        const state = errorState(problem);
        if (state !== "error") router.replace(`/incidents/status?state=${state}`);
        else setLoadError("사건 목록을 불러오지 못했습니다.");
      });
    return () => controller.abort();
  }, [tab, filters, revision, router]);

  const me = data?.employeeProfile.employeeId;
  const rows = (data?.content ?? []).filter((item) =>
    (tab !== "mine" || item.assignment.assignedEmployeeId === me) &&
    (tab !== "waiting" || item.deadline !== null) &&
    (!filters.analysis || item.analysisStatus === filters.analysis));
  if (tab === "waiting") rows.sort((a, b) => (a.deadline ?? "").localeCompare(b.deadline ?? ""));

  const counts = data?.countsByStatus ?? {};
  const stats = [
    { label: "전체 접수", value: data && Object.values(counts).reduce((sum, count) => sum + count, 0) },
    { label: "검토 중", value: data && (counts.IN_REVIEW ?? 0) },
    { label: "보완 기한 임박", value: data?.urgentCount, urgent: true },
    { label: "미배정", value: data?.unassignedCount },
  ];

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setFilters({
      keyword: String(form.get("keyword") ?? "").trim(),
      analysis: String(form.get("analysis") ?? ""),
      applicationType: String(form.get("applicationType") ?? ""),
    });
  }

  async function assign(item: EmployeeIncidentListItem) {
    setAssigning(item.incidentId);
    setNotice("");
    try {
      await assignEmployeeIncident(String(item.incidentId));
      router.push(`/incidents/${item.incidentId}`);
    } catch (problem) {
      const state = errorState(problem);
      if (state === "session") router.replace("/incidents/status?state=session");
      else if (problem instanceof EmployeeApiError && problem.status === 409) {
        setNotice(`${item.incidentNumber}은(는) 다른 직원이 먼저 담당했습니다. 목록을 새로 불러왔습니다.`);
        setRevision((value) => value + 1);
      } else setNotice("담당 배정에 실패했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setAssigning(undefined);
    }
  }

  return <main className={css.page}>
    <header className={css.intro}>
      <h1>사건 관리 대시보드</h1>
      <p>직원이 어떤 사건을 먼저 처리해야 하는지 파악합니다.</p>
    </header>
    <section className={css.stats} aria-label="사건 현황">
      {stats.map((stat) => <div key={stat.label} className={css.stat}>
        <p>{stat.label}</p>
        <strong data-urgent={stat.urgent && !!stat.value || undefined}>{stat.value ?? "—"}</strong>
      </div>)}
    </section>
    <form key={JSON.stringify(filters)} className={css.search} onSubmit={search} onReset={() => setFilters(emptyFilters)}>
      <input name="keyword" type="search" placeholder="🔍 사건번호, 고객명 검색" aria-label="사건번호, 고객명 검색" defaultValue={filters.keyword} />
      <select name="analysis" aria-label="AI 분석 상태" defaultValue={filters.analysis}>
        <option value="">AI 분석 전체</option>
        {Object.entries(analysisBadges).map(([value, { label }]) => <option key={value} value={value}>{label}</option>)}
      </select>
      <select name="applicationType" aria-label="신청 절차" defaultValue={filters.applicationType}>
        <option value="">전체 절차</option><option value="REFUND">환급</option><option value="COMPENSATION">자율배상</option>
      </select>
      <button type="submit" className={css.primary}>검색</button>
      <button type="reset" className={css.secondary}>초기화</button>
    </form>
    <nav className={css.tabs} aria-label="사건 목록 구분">
      {dashboardTabs.map((item) => <Link key={item.key} href={dashboardTabHref(item.key)} aria-current={item.key === tab ? "page" : undefined}>{item.label}</Link>)}
    </nav>
    <section className={css.tableCard}>
      {notice && <p role="alert" className={css.notice}>{notice}</p>}
      <table className={css.table}>
        <thead><tr>
          <th>사건번호</th><th>고객명</th><th>신청 절차</th><th className={css.right}>피해액</th><th>AI 분석</th><th>보완 기한</th><th>담당</th><th className={css.center}>조치</th>
        </tr></thead>
        <tbody>
          {loadError ? <tr><td colSpan={8} className={css.empty} role="alert">{loadError}</td></tr>
            : !data ? <tr><td colSpan={8} className={css.empty} role="status">불러오는 중입니다.</td></tr>
              : rows.length === 0 ? <tr><td colSpan={8} className={css.empty}>표시할 사건이 없습니다.</td></tr>
                : rows.map((item) => {
                  const analysis = item.analysisStatus ? analysisBadges[item.analysisStatus] : undefined;
                  const badge = deadlineBadge(item.deadline);
                  const assignee = item.assignment.assignedEmployeeName;
                  return <tr key={item.incidentId}>
                    <th scope="row">{item.incidentNumber}</th>
                    <td>{item.customerMaskedName ?? "—"}</td>
                    <td>{procedureOf(item)}</td>
                    <td className={css.right}>{item.damageAmount === null ? "—" : `${item.damageAmount.toLocaleString("ko-KR")}원`}</td>
                    <td>{analysis ? <span className={css.badge} data-tone={analysis.tone}>{analysis.label}</span> : "—"}</td>
                    <td>{badge ? <span className={css.badge} data-tone={badge.tone}>{badge.label}</span> : "—"}</td>
                    <td className={assignee ? undefined : css.muted}>{assignee ?? "미배정"}</td>
                    <td className={css.center}>{assignee
                      ? <Link className={css.outline} href={`/incidents/${item.incidentId}`}>상세 보기</Link>
                      : <button type="button" className={css.primary} disabled={assigning !== undefined} onClick={() => void assign(item)}>
                        {assigning === item.incidentId ? "배정 중" : "담당하기"}</button>}</td>
                  </tr>;
                })}
        </tbody>
      </table>
      <p className={css.privacy}>※ 개인정보 보호법 제18조 및 제59조에 따라 고객정보의 목적 외 이용, 무단 제공 및 누설을 금합니다. 고객명은 마스킹되어 표시됩니다.</p>
    </section>
  </main>;
}
