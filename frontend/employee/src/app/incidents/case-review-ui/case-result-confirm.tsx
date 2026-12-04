"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { caseReviewHref, completedCasesHref } from "../../case-review-routes";
import { compensationReviewHref } from "../../compensation-review-routes";
import {
  EmployeeApiError, errorState, getEmployeeIncident, latestReport, type IncidentInclude, type IncidentSummary,
} from "../../employee-service";
import { applicationStatusLabel } from "../../incident-data";
import styles from "../../page.module.css";
import { refundReviewHref } from "../../refund-review-routes";
import { supplementHref } from "../../supplement-routes";
import { Panel } from "../compensation-review-ui/review-layout";
import { dateTime, requestStatusLabels, targetLabel, typeLabels } from "../supplement-ui/supplement-confirm";
import { ActionLink, InfoCard, MoreActions, TextLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import css from "./case-review.module.css";

const decisionLabels: Record<string, string> = { SUBMIT_TO_FSS: "금감원 제출", APPROVE: "승인", REJECT: "반려" };
// 모르는 값은 코드를 그대로 보여 줘 데이터 불일치가 드러나게 한다.
const decisionLabel = (decisionType: string) => decisionLabels[decisionType] ?? decisionType;
// 백엔드 Application.isTerminal과 같은 기준이다. 사건은 모든 신청 절차가 끝나면 종결된다.
const finishedStatuses = ["FSS_SUBMITTED", "REJECTED", "WITHDRAWN", "COMPLETED"];
const outcomeInclude: IncidentInclude[] = ["DECISIONS"];
const historyInclude: IncidentInclude[] = ["NOTES", "SUPPLEMENTS", "DECISIONS"];

// report가 "latest"면 보고서 목록을 받은 뒤 최신 버전 내용을 한 번 더 받는다. 목록에 오는 reportDetail은 고른 버전 하나뿐이다.
async function loadIncident(incidentId: string, signal: AbortSignal, include: IncidentInclude[], report?: number | "latest") {
  const first = await getEmployeeIncident(incidentId, signal, include, typeof report === "number" ? report : undefined);
  const latest = report === "latest" && first.reports ? latestReport(first.reports) : undefined;
  return latest ? getEmployeeIncident(incidentId, signal, include, latest.reportId) : first;
}

// 담당이 아니면(applications가 null) 403 상태 화면으로 보낸다. 반환하는 reload로 다시 불러온다.
export function useCaseIncident(incidentId: string, include: IncidentInclude[], report?: number | "latest") {
  const router = useRouter();
  const [incident, setIncident] = useState<IncidentSummary>();
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    loadIncident(incidentId, controller.signal, include, report).then((loaded) => {
      if (!loaded.applications) {
        router.replace(`/incidents/status?state=${errorState(new EmployeeApiError(403))}`);
        return;
      }
      setIncident(loaded);
    }).catch((error: unknown) => {
      if (controller.signal.aborted) return;
      router.replace(`/incidents/status?state=${errorState(error)}`);
    });
    return () => controller.abort();
  }, [incidentId, include, report, router, reloadKey]);

  return { incident, reload: () => setReloadKey((key) => key + 1) };
}

const won = (amount: number) => `${amount.toLocaleString("ko-KR")}원`;
const detailHref = (incidentId: string) => `/incidents/${encodeURIComponent(incidentId)}`;

function Loading({ incidentId, title }: { incidentId: string; title: string }) {
  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title={title} />
    <p role="status">{title} 내용을 불러오는 중입니다.</p>
    <div className={styles.actions}><ActionLink href={detailHref(incidentId)}>사건 상세</ActionLink></div>
  </main>;
}

export function CaseOutcomeConfirm({ incidentId }: { incidentId: string }) {
  const { incident } = useCaseIncident(incidentId, outcomeInclude);
  if (!incident?.applications) return <Loading incidentId={incidentId} title="결과 통지·종결" />;

  const { applications, decisions = [] } = incident;
  const closed = incident.incident.status === "CLOSED";
  const unfinished = applications.filter(({ status }) => !finishedStatuses.includes(status));
  // 같은 신청의 결정은 versionNo 내림차순으로 오므로 처음 만나는 것이 최신이다.
  const latestOf = (applicationId: number) => decisions.find((decision) => decision.applicationId === applicationId);

  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail={<span>{incident.incident.incidentNumber}</span>} title="결과 통지·종결"
      description="신청한 절차별 결정과 사건 종결 상태를 확인합니다." />
    <div className={work.columns}>
      <Panel title="신청 절차별 결정">
        {applications.map(({ applicationId, applicationType, status }) => {
          const decision = latestOf(applicationId);
          return <div key={applicationId} className={css.expandRecord}>
            <p><strong>{typeLabels[applicationType]}</strong> · {applicationStatusLabel(status)}</p>
            {decision ? <>
              <p>결정 · {decisionLabel(decision.decisionType)}{decision.previousDecisionId !== null && " (정정된 결정)"}</p>
              <p>고객 안내 문구 · {decision.noticeText || "없음"}</p>
              {decision.amount !== null && <p>금액 · {won(decision.amount)}</p>}
              <p>결정 시각 · {dateTime(decision.decidedAt)}</p>
            </> : <p>아직 결정이 없습니다.</p>}
          </div>;
        })}
      </Panel>
      <Panel title="사건 종결">
        <InfoCard label="사건 상태" description={closed ? "종결" : "진행 중"} />
        {closed && <InfoCard label="종결 시각" description={dateTime(incident.incident.closedAt)} />}
        {!closed && <div className={css.expandRecord}>
          <p><strong>끝나지 않은 절차</strong></p>
          {unfinished.map(({ applicationId, applicationType, status }) =>
            <p key={applicationId}>{typeLabels[applicationType]} · {applicationStatusLabel(status)}</p>)}
          <TextLink href={detailHref(incidentId)}>사건 상세에서 확인</TextLink>
        </div>}
      </Panel>
    </div>
    <div className={styles.actions}>
      <ActionLink href={caseReviewHref(incidentId, "history")}>사건 처리 이력</ActionLink>
      <ActionLink href={detailHref(incidentId)}>사건 상세</ActionLink>
      {closed && <ActionLink href={completedCasesHref}>처리 완료 목록</ActionLink>}
    </div>
  </main>;
}

type HistoryKind = "received" | "supplement" | "decision" | "closed";
type HistoryFilter = "all" | "supplement" | "decision" | "closed" | "memo";
type HistoryRecord = { key: string; kind: HistoryKind; at: string; label: string; status: string; note: string; href: string };

const historyFilters: { value: HistoryFilter; label: string }[] = [
  { value: "all", label: "전체" }, { value: "supplement", label: "보완·재제출" }, { value: "decision", label: "심사 결정" },
  { value: "closed", label: "통지·종결" }, { value: "memo", label: "담당자 메모" },
];

function historyRecords(incidentId: string, { incident, applications, supplementRequests, decisions }: IncidentSummary): HistoryRecord[] {
  const typeOf = (applicationId: number) => {
    const found = applications?.find((application) => application.applicationId === applicationId);
    if (!found) throw new Error(`결정(신청 ${applicationId})에 해당하는 신청 절차가 없습니다.`);
    return found.applicationType;
  };
  const records: HistoryRecord[] = [];
  if (incident.submittedAt) {
    records.push({ key: "received", kind: "received", at: incident.submittedAt, label: "피해구제 접수", status: "접수 완료",
      note: "시스템", href: detailHref(incidentId) });
  }
  for (const request of supplementRequests ?? []) {
    const href = supplementHref(incidentId, "history");
    if (request.sentAt) {
      records.push({ key: `request-${request.requestId}`, kind: "supplement", at: request.sentAt, label: `보완 요청 발송 · ${targetLabel(request)}`,
        status: requestStatusLabels[request.status] ?? request.status, href,
        note: `요청 자료: ${request.requestedItems.join(", ") || "없음"}\n고객 안내문: ${request.message}` });
    }
    for (const response of request.responses) {
      records.push({ key: `response-${response.responseId}`, kind: "supplement", at: response.submittedAt, label: `고객 답변 · ${targetLabel(request)}`,
        status: "답변 접수", href,
        note: `${response.message || "답변 메시지 없음"}\n재제출 파일: ${response.evidenceFiles.map((file) => file.fileName).join(", ") || "없음"}` });
    }
  }
  for (const decision of decisions ?? []) {
    const type = typeOf(decision.applicationId);
    records.push({ key: `decision-${decision.decisionId}`, kind: "decision", at: decision.decidedAt,
      label: `${typeLabels[type]} 결정 v${decision.versionNo}${decision.previousDecisionId !== null ? " · 정정" : ""}`,
      status: decisionLabel(decision.decisionType), href: type === "REFUND" ? refundReviewHref(incidentId) : compensationReviewHref(incidentId),
      note: `내부 사유: ${decision.reason}\n고객 안내 문구: ${decision.noticeText || "없음"}${decision.amount !== null ? `\n금액: ${won(decision.amount)}` : ""}` });
  }
  if (incident.closedAt) {
    records.push({ key: "closed", kind: "closed", at: incident.closedAt, label: "사건 종결", status: "종결",
      note: "모든 신청 절차가 끝나 사건이 종결되었습니다.", href: caseReviewHref(incidentId, "outcome") });
  }
  return records.sort((a, b) => new Date(a.at).getTime() - new Date(b.at).getTime());
}

function Notes({ notes }: { notes: NonNullable<IncidentSummary["notes"]> }) {
  if (!notes.length) return <p>등록된 메모가 없습니다.</p>;
  return <ul>{notes.map(({ noteId, content, createdAt }) => <li key={noteId}>
    <time dateTime={createdAt}>{dateTime(createdAt)}</time> {content}
  </li>)}</ul>;
}

export function CaseHistoryConfirm({ incidentId }: { incidentId: string }) {
  const { incident } = useCaseIncident(incidentId, historyInclude);
  const [filter, setFilter] = useState<HistoryFilter>("all");
  if (!incident?.applications) return <Loading incidentId={incidentId} title="사건 처리 이력" />;

  const records = historyRecords(incidentId, incident);
  const shown = filter === "all" ? records : records.filter(({ kind }) => kind === filter);
  const notes = incident.notes ?? [];

  return <main className={`${styles.main} ${css.wide}`}>
    <WorkspaceTitle trail="처리 이력" title="사건별 업무 처리 이력"
      description="사건 접수부터 보완, 심사 결정, 종결까지 처리 결과를 확인합니다.">
      <MoreActions><TextLink href={caseReviewHref(incidentId, "report")}>통합 사건 보고서</TextLink>
        <TextLink href={detailHref(incidentId)}>사건 상세</TextLink>
        <TextLink href={caseReviewHref(incidentId, "outcome")}>결과 통지·종결</TextLink>
        <TextLink href={supplementHref(incidentId, "history")}>보완 요청 상세 이력</TextLink>
      </MoreActions>
    </WorkspaceTitle>
    <div className={`${css.split} ${css.history}`}>
      <section className={work.panel}>
        <h2>업무별 처리 기록</h2>
        <label className={css.historySelect}>기록 유형 <select value={filter} onChange={(event) => setFilter(event.target.value as HistoryFilter)}>
          {historyFilters.map(({ value, label }) => <option key={value} value={value}>{label}</option>)}
        </select></label>
        <div className={css.recordList}>
          {filter === "memo" ? <Notes notes={notes} /> : shown.length === 0 ? <p>기록이 없습니다.</p> : shown.map(({ key, at, label, status, note, href }) =>
            <details className={css.expandRecord} key={key}>
              <summary><strong>{label}</strong><span>{status}</span></summary>
              <p>{dateTime(at)}</p><p>{note}</p><TextLink href={href}>관련 화면 보기</TextLink>
            </details>)}
        </div>
      </section>
      {filter !== "memo" && <section className={work.panel}>
        <h2>담당자 메모</h2>
        <Notes notes={notes} />
      </section>}
    </div>
  </main>;
}
