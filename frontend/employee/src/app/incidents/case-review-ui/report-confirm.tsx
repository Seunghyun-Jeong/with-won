"use client";

import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { caseReviewHref } from "../../case-review-routes";
import {
  conflictMessage, downloadReportPdf, EmployeeApiError, errorState, latestReport, updateReport,
  type IncidentInclude, type ReportSection,
} from "../../employee-service";
import styles from "../../page.module.css";
import { primary } from "../compensation-review-ui/review-layout";
import { dateTime } from "../supplement-ui/supplement-confirm";
import { ActionLink, TextLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import css from "./case-review.module.css";
import { useCaseIncident } from "./case-result-confirm";

const reportsInclude: IncidentInclude[] = ["REPORTS"];
const noReport = "아직 생성된 보고서가 없습니다. 보고서는 AI 보고서 생성(직원-41)이 생기면 만들어집니다.";

// 저장된 값이 형식에 맞지 않으면 null이라 화면이 읽을 수 없다고 알린다.
function parseSections(json: string): ReportSection[] | null {
  try {
    const sections: unknown = JSON.parse(json);
    return Array.isArray(sections) ? sections as ReportSection[] : null;
  } catch {
    return null;
  }
}

export function ReportVersionsConfirm({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const [picked, setPicked] = useState<number>();
  const [downloading, setDownloading] = useState(false);
  const { incident } = useCaseIncident(incidentId, reportsInclude, picked ?? "latest");
  if (!incident) return <section className={css.versionHistory} aria-label="심사 보고서 버전 이력">
    <p role="status">보고서를 불러오는 중입니다.</p>
  </section>;

  const reports = incident.reports ?? [];
  const current = picked ?? latestReport(reports)?.reportId;
  const detail = incident.reportDetail?.reportId === current ? incident.reportDetail : undefined;
  const sections = detail ? parseSections(detail.sections) : undefined;

  async function download() {
    if (!detail || !incident) return;
    setDownloading(true);
    try {
      const url = URL.createObjectURL(await downloadReportPdf(detail.reportId));
      const link = document.createElement("a");
      link.href = url;
      link.download = `${incident.incident.incidentNumber}-보고서-v${detail.versionNo}.pdf`;
      link.click();
      URL.revokeObjectURL(url);
    } catch (error) {
      router.replace(`/incidents/status?state=${errorState(error)}`);
    } finally {
      setDownloading(false);
    }
  }

  return <section className={css.versionHistory} aria-label="심사 보고서 버전 이력">
    <h2>심사 보고서 버전 이력</h2>
    {reports.length === 0 ? <p>{noReport}</p> : <>
      <label className={css.historySelect}>버전 <select value={current} onChange={(event) => setPicked(Number(event.target.value))}>
        {[...reports].sort((a, b) => b.versionNo - a.versionNo).map(({ reportId, versionNo }) =>
          <option key={reportId} value={reportId}>v{versionNo}{reportId === latestReport(reports)?.reportId ? " (최신)" : ""}</option>)}
      </select></label>
      {!detail ? <p role="status">선택한 버전을 불러오는 중입니다.</p>
        : !sections ? <p role="alert" className={css.error}>보고서 내용을 읽을 수 없습니다.</p>
        : <>
          {detail.confirmedAt && <p>확정 {dateTime(detail.confirmedAt)}</p>}
          <dl>{sections.map(({ heading, content }) => <div key={heading}><dt>{heading}</dt><dd>{content}</dd></div>)}</dl>
          <div className={styles.actions}>
            <button className={styles.button} type="button" disabled={downloading} onClick={download}>
              {downloading ? "PDF를 만드는 중" : "PDF 받기"}
            </button>
          </div>
        </>}
    </>}
  </section>;
}

export function ReportEditConfirm({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const { incident, reload } = useCaseIncident(incidentId, reportsInclude, "latest");
  const [draft, setDraft] = useState<{ reportId: number; contents: string[] }>();
  const [reason, setReason] = useState("");
  const [message, setMessage] = useState("");
  const [saving, setSaving] = useState(false);
  const report = caseReviewHref(incidentId, "report");

  if (!incident) return <main className={`${styles.main} ${css.wide}`}>
    <WorkspaceTitle title="심사 보고서 편집" />
    <p role="status">보고서를 불러오는 중입니다.</p>
  </main>;

  const detail = incident.reportDetail;
  const sections = detail ? parseSections(detail.sections) : null;
  const back = <TextLink href={report}>보고서로 돌아가기</TextLink>;
  if (!detail || !sections) return <main className={`${styles.main} ${css.wide}`}>
    <WorkspaceTitle title="심사 보고서 편집">{back}</WorkspaceTitle>
    {detail ? <p role="alert" className={css.error}>보고서 내용을 읽을 수 없습니다.</p> : <p>{noReport}</p>}
    <div className={styles.actions}><ActionLink href={report}>보고서 보기</ActionLink></div>
  </main>;
  if (!incident.permissions.canEdit) return <main className={`${styles.main} ${css.wide}`}>
    <WorkspaceTitle title="심사 보고서 편집">{back}</WorkspaceTitle>
    <p>담당 직원만 보고서를 편집할 수 있습니다.</p>
  </main>;

  // 다시 불러와 최신 보고서가 바뀌면 이전 입력은 버리고, 사건 버전만 바뀐 경우에는 입력을 그대로 둔다.
  const contents = draft?.reportId === detail.reportId ? draft.contents : sections.map(({ content }) => content);

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!detail || !sections || !incident) return;
    if (contents.some((content) => content.trim() === "") || reason.trim() === "") {
      setMessage("비어 있는 본문이 있거나 변경 사유가 없습니다. 모두 입력해 주세요.");
      return;
    }
    setSaving(true);
    setMessage("");
    try {
      await updateReport(detail.reportId, {
        sections: sections.map(({ heading }, index) => ({ heading, content: contents[index].trim() })),
        reason: reason.trim(), version: incident.version,
      });
      router.replace(report);
    } catch (error) {
      if (error instanceof EmployeeApiError && error.status === 409) {
        setMessage(conflictMessage);
        reload();
      } else {
        router.replace(`/incidents/status?state=${errorState(error)}`);
      }
    } finally {
      setSaving(false);
    }
  }

  return <main className={`${styles.main} ${css.wide}`}>
    <WorkspaceTitle trail={<span>{incident.incident.incidentNumber}</span>} title="심사 보고서 편집" description="최신 보고서를 새 버전으로 저장합니다.">
      {back}
    </WorkspaceTitle>
    <form className={work.panel} onSubmit={save}>
      <div className={css.dialogBody}>
        <span className={css.versionTag}>v{detail.versionNo} 기준 · 저장하면 v{detail.versionNo + 1}</span>
        <div className={css.editorColumns}>
          {sections.map(({ heading }, index) => <label key={heading}><strong>{heading}</strong>
            <textarea rows={6} value={contents[index]}
              onChange={(event) => setDraft({ reportId: detail.reportId, contents: contents.map((content, i) => i === index ? event.target.value : content) })} />
          </label>)}
        </div>
        <label className={css.readonlyField}><strong>변경 사유</strong>
          <textarea rows={3} value={reason} onChange={(event) => setReason(event.target.value)} placeholder="보고서 변경 사유를 작성합니다." />
        </label>
        {message && <p role="alert" className={css.error}>{message}</p>}
      </div>
      <footer className={css.dialogFooter}>
        <p>이전 버전은 보고서 화면의 버전 목록에서 확인할 수 있습니다.</p>
        <button className={primary} type="submit" disabled={saving}>{saving ? "저장하는 중" : "새 버전 저장"}</button>
      </footer>
    </form>
  </main>;
}
