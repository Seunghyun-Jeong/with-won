"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState, type FormEvent } from "react";
import { assignEmployeeIncident, EmployeeApiError, errorState, listEmployeeIncidents } from "../../employee-service";
import {
  applicationStatusLabel, refundAfterSubmissionStatuses, refundClosedStatuses, type EmployeeIncidentListItem, type EmployeeIncidentListResponse } from "../../incident-data";
import { AccessRequestDialog } from "./access-request-dialog";
import { dashboardTabHref, dashboardTabs, parseDashboardTab, type DashboardTab } from "./dashboard-tabs";
import css from "./dashboard.module.css";

const fraudTypes = [
  ["AGENCY_IMPERSONATION", "기관 사칭"],
  ["FAMILY_IMPERSONATION", "가족·지인 사칭"],
  ["LOAN_SCAM", "대출 빙자"],
  ["SMISHING", "스미싱"],
  ["OTHER", "기타"],
];

const seoulCalendar = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Asia/Seoul",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
});

function formatDate(value: string | null) {
  return value ? value.slice(0, 10).replaceAll("-", ".") : "—";
}

// 배지 색: 끝난 지급은 초록, 반려는 빨강, 금감원·영업점·고객 쪽 응답을 기다리는 단계는 주황, 은행 안에서 진행 중이거나 철회는 회색.
const completedStatuses = ["REFUNDED", "PAID", "COMPLETED"];
const waitingStatuses = ["FSS_SUBMITTED", "FSS_DECIDED", "REFUND_CONFIRMED", "OBJECTION_PERIOD", "CLAIM_EXTINGUISHED", "REFUND_NOTIFIED",
  "BRANCH_NOTIFIED", "BRANCH_PAID", "APPROVED", "PAYOUT_PENDING", "AWAITING_SUPPLEMENT", "SUPPLEMENT_REQUESTED", "WAITING_REFUND_RESULT"];
const toneOf = (status: string) => status === "REJECTED" ? "red" : completedStatuses.includes(status) ? "green"
  : waitingStatuses.includes(status) ? "amber" : "gray";

// 자율배상은 환급금이 확정돼야 배상액을 계산할 수 있다(서버 EMP-31이 막음). 그동안 자율배상 상태는 "심사 중" 그대로라
// 환급이 아직 금감원 결과 전이면 "환급 결과 대기"로 보여 준다. 환급 신청이 없거나 반려·철회로 끝났으면 기다릴 것이 없다.
const reviewingStatuses = ["REVIEW", "UNDER_REVIEW"];
function waitsForRefund(refundStatus: string | undefined) {
  if (!refundStatus || refundStatus === "DRAFT" || refundClosedStatuses.includes(refundStatus)) return false;
  return refundStatus === "FSS_SUBMITTED" || !refundAfterSubmissionStatuses.includes(refundStatus);
}

function ApplicationStatus({ item, type }: { item: EmployeeIncidentListItem; type: "REFUND" | "COMPENSATION" }) {
  const statusOf = (kind: "REFUND" | "COMPENSATION") => item.applications.find((application) => application.applicationType === kind)?.status;
  const raw = statusOf(type);
  if (!raw || raw === "DRAFT") return <>—</>;
  const status = type === "COMPENSATION" && reviewingStatuses.includes(raw) && waitsForRefund(statusOf("REFUND")) ? "WAITING_REFUND_RESULT" : raw;
  return <span className={css.badge} data-tone={toneOf(status)}>{applicationStatusLabel(status)}</span>;
}

// 보완 기한은 고객이 아직 답하지 않은 보완 요청 중 가장 이른 기한이다(EMP-02 deadline).
function deadlineBadge(deadline: string | null) {
  if (!deadline) return undefined;
  const today = Object.fromEntries(seoulCalendar.formatToParts(new Date()).map(({ type, value }) => [type, value]));
  const start = Date.UTC(Number(today.year), Number(today.month) - 1, Number(today.day));
  const [y, m, d] = deadline.slice(0, 10).split("-").map(Number);
  const days = Math.round((Date.UTC(y, m - 1, d) - start) / 86_400_000);
  const label = days >= 0 ? `보완 D-${days}` : `보완 D+${-days}`;
  const description = days < 0 ? `보완 제출 기한 ${-days}일 지남`
    : days === 0 ? "오늘 보완 제출 마감" : `보완 제출까지 ${days}일`;
  const tone = days <= 1 ? "red" : days <= 3 ? "amber" : "gray";
  return { label, description, tone };
}

function queryFor(tab: DashboardTab, keyword: string, fraudType: string) {
  const query = new URLSearchParams();
  if (keyword) query.set("keyword", keyword);
  if (fraudType) query.set("fraudType", fraudType);
  if (tab === "mine") query.set("assignmentStatus", "ASSIGNED");
  if (tab === "unassigned") query.set("assignmentStatus", "UNASSIGNED");
  return query;
}

export function IncidentDashboard() {
  const router = useRouter();
  const tab = parseDashboardTab(useSearchParams().get("tab"));
  const [keyword, setKeyword] = useState("");
  const [fraudType, setFraudType] = useState("");
  const [data, setData] = useState<EmployeeIncidentListResponse>();
  const [loadError, setLoadError] = useState("");
  const [assigning, setAssigning] = useState<number>();
  const [notice, setNotice] = useState("");
  const [restrictedCase, setRestrictedCase] = useState<{ incidentId: number; number: string; assignee: string }>();
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    listEmployeeIncidents(queryFor(tab, keyword, fraudType), controller.signal)
      .then((result) => { setData(result); setLoadError(""); })
      .catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        const state = errorState(problem);
        if (state !== "error") router.replace(`/incidents/status?state=${state}`);
        else setLoadError("사건 목록을 불러오지 못했습니다.");
      });
    return () => controller.abort();
  }, [tab, keyword, fraudType, revision, router]);

  const me = data?.employeeProfile.employeeId;
  const rows = (data?.content ?? []).filter((item) =>
    (tab !== "mine" || item.assignment.assignedEmployeeId === me) &&
    (tab !== "waiting" || item.deadline !== null));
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
    setKeyword(String(form.get("keyword") ?? "").trim());
    setFraudType(String(form.get("fraudType") ?? ""));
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
    <form key={`${keyword}:${fraudType}`} className={css.search} onSubmit={search} onReset={() => {
      setKeyword("");
      setFraudType("");
    }}>
      <input name="keyword" type="search" placeholder="🔍 사건번호, 고객명 검색" aria-label="사건번호, 고객명 검색" defaultValue={keyword} />
      <select name="fraudType" aria-label="사기 수법" defaultValue={fraudType}>
        <option value="">사기 수법 전체</option>
        {fraudTypes.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
      </select>
      <button type="submit" className={css.primary}>검색</button>
      <button type="reset" className={css.secondary}>초기화</button>
    </form>
    <nav className={css.tabs} aria-label="사건 목록 구분">
      {dashboardTabs.map((item) => <Link key={item.key} href={dashboardTabHref(item.key)} aria-current={item.key === tab ? "page" : undefined}>{item.label}</Link>)}
    </nav>
    <section className={css.tableCard}>
      {notice && <p role="alert" className={css.notice}>{notice}</p>}
      <div key={`${tab}:${keyword}:${fraudType}`} className={css.tableScroll} role="region" aria-label="사건 목록" tabIndex={0}>
        <table className={css.table}>
          <thead><tr>
            <th scope="col">사건번호</th><th scope="col">접수일</th><th scope="col">사기 수법</th><th scope="col">환급 상태</th><th scope="col">자율배상 심사 상태</th><th scope="col">담당자</th><th scope="col" className={css.center}>조치</th>
          </tr></thead>
          <tbody>
            {loadError ? <tr><td colSpan={7} className={css.empty} role="alert">{loadError}</td></tr>
              : !data ? <tr><td colSpan={7} className={css.empty} role="status">불러오는 중입니다.</td></tr>
                : rows.length === 0 ? <tr><td colSpan={7} className={css.empty}>표시할 사건이 없습니다.</td></tr>
                  : rows.map((item) => {
                    const badge = deadlineBadge(item.deadline);
                    const fraudLabel = fraudTypes.find(([value]) => value === item.fraudType)?.[1];
                    const assignee = item.assignment.assignedEmployeeName;
                    return <tr key={item.incidentId} className={css.incidentRow}>
                      <th scope="row">
                        <span className={css.incidentNumber}>
                          {item.incidentNumber}
                          {badge && <span className={css.badge} data-tone={badge.tone} title={badge.description}>{badge.label}</span>}
                        </span>
                      </th>
                      <td>{formatDate(item.submittedAt)}</td>
                      <td>{fraudLabel ? <span className={css.badge} data-tone="blue">{fraudLabel}</span> : <span className={css.muted}>미분류</span>}</td>
                      <td><ApplicationStatus item={item} type="REFUND" /></td>
                      <td><ApplicationStatus item={item} type="COMPENSATION" /></td>
                      <td className={assignee ? undefined : css.muted}>{assignee ?? "미배정"}</td>
                      <td className={css.center}>{assignee
                        ? item.assignment.assignedEmployeeId === me
                          ? <Link className={css.outline} href={`/incidents/${item.incidentId}`}>상세 보기</Link>
                          : <button type="button" className={css.outline} onClick={() => setRestrictedCase({
                            incidentId: item.incidentId, number: item.incidentNumber, assignee,
                          })}>상세 보기</button>
                        : <button type="button" className={css.primary} disabled={assigning !== undefined} onClick={() => void assign(item)}>
                          {assigning === item.incidentId ? "배정 중" : "담당하기"}</button>}</td>
                    </tr>;
                  })}
          </tbody>
        </table>
      </div>
      <p className={css.privacy}>※ 개인정보 보호법 제18조 및 제59조에 따라 고객정보의 목적 외 이용, 무단 제공 및 누설을 금합니다.</p>
    </section>
    {restrictedCase && <AccessRequestDialog key={restrictedCase.incidentId} {...restrictedCase}
      onClose={() => setRestrictedCase(undefined)} />}
  </main>;
}
