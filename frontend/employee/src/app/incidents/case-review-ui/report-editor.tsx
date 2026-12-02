"use client";

import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { caseReviewHref } from "../../case-review-routes";
import styles from "../../page.module.css";
import { primary } from "../compensation-review-ui/review-layout";
import { saveReviewValue, useReviewDraft, useReviewValue } from "../review-ui/review-session";
import { TextLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { completedCases } from "./completed-cases-data";
import css from "./case-review.module.css";

const field = "case-review.report-versions";
const demoSummary = "전화로 송금을 유도한 사건입니다. 거래 TR-002의 고객 자료와 은행 원장에 표시된 시각이 다릅니다.";
type ReportVersion = { number: number; summary: string; review: string; reason: string };

function useVersions(incidentId: string): ReportVersion[] {
  const value = useReviewValue(incidentId, field);
  try {
    return value ? JSON.parse(value) : [];
  } catch {
    return [];
  }
}

export function ReportVersions({ incidentId }: { incidentId: string }) {
  const versions = useVersions(incidentId);
  return <section className={css.versionHistory} aria-label="심사 보고서 버전 이력">
    <h2>심사 보고서 버전 이력</h2>
    {[...versions].reverse().map(({ number, summary, review, reason }) => <details key={number} open={number === versions.at(-1)?.number}>
      <summary>직원 편집본 v{number}</summary>
      <dl><dt>사건 요약</dt><dd>{summary}</dd><dt>담당자 검토 내용</dt><dd>{review}</dd><dt>변경 사유</dt><dd>{reason}</dd></dl>
    </details>)}
    <details><summary>AI 생성 원본 v1</summary><p>{incidentId === "125" ? demoSummary : "완료 사건의 AI 심사 보고서 시연 기록입니다."}</p></details>
  </section>;
}

export function ReportEditor({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const versions = useVersions(incidentId);
  const latest = versions.at(-1);
  const number = (latest?.number ?? 1) + 1;
  const [error, setError] = useState("");
  const report = caseReviewHref(incidentId, "report");
  const sample = completedCases.find(({ id }) => id === incidentId);

  const [draft, setDraft] = useReviewDraft(incidentId, "case-review.report-draft");
  const editing: Omit<ReportVersion, "number"> = draft ? JSON.parse(draft) : {
    summary: latest?.summary ?? (sample ? `${sample.type} 사건 · 심사 완료` : demoSummary),
    review: latest?.review ?? "", reason: "",
  };

  function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const next = {
      number,
      summary: String(data.get("summary") ?? "").trim(),
      review: String(data.get("review") ?? "").trim(),
      reason: String(data.get("reason") ?? "").trim(),
    };
    if (!next.summary || !next.review || !next.reason) {
      setError("사건 요약, 검토 내용과 변경 사유를 모두 입력해 주세요.");
      return;
    }
    saveReviewValue(incidentId, field, JSON.stringify([...versions, next]));
    setDraft("");
    router.replace(report);
  }

  return <main className={`${styles.main} ${css.wide}`}>
    <WorkspaceTitle title="심사 보고서 편집" description="직원 편집본을 새 버전으로 저장합니다.">
      <TextLink href={report}>보고서로 돌아가기</TextLink>
    </WorkspaceTitle>
    <div className={css.reportEditing}>
    <form className={work.panel} onSubmit={save}>
      <div className={css.dialogBody}>
        <span className={css.versionTag}>직원 편집본 v{number}</span>
        <div className={css.editorColumns}>
          <label><strong>사건 요약</strong><textarea name="summary" rows={5} required value={editing.summary}
            onChange={(event) => setDraft(JSON.stringify({ ...editing, summary: event.target.value }))} /></label>
          <label><strong>담당자 검토 내용</strong><textarea name="review" rows={7} required value={editing.review}
            onChange={(event) => setDraft(JSON.stringify({ ...editing, review: event.target.value }))}
            placeholder="확인한 근거와 검토 결과를 기록합니다." /></label>
        </div>
        <div className={css.readonlyField}><strong>시스템 금액 · 읽기 전용</strong>
          <p>피해금액 {sample?.amount ?? "2,650,000원"} · {sample ? `자율배상 ${sample.compensation}` : "자율배상액은 절차별 심사에서 확인"}</p></div>
        <label className={css.readonlyField}><strong>변경 사유</strong><textarea name="reason" rows={4} required value={editing.reason}
          onChange={(event) => setDraft(JSON.stringify({ ...editing, reason: event.target.value }))} placeholder="보고서 변경 사유를 작성합니다." /></label>
        {error && <p role="alert" className={css.error}>{error}</p>}
      </div>
      <footer className={css.dialogFooter}>
        <p>{draft ? "작성 중인 내용은 이 탭에서 유지됩니다." : "이전 직원 편집본은 이력에서 확인할 수 있습니다."}</p>
        <button className={primary} type="submit">새 버전 저장</button>
      </footer>
    </form>
    <aside className={work.panel}>
      <TextLink href={`/incidents/${encodeURIComponent(incidentId)}#evidence`}>사건 증빙 확인</TextLink>
      <ReportVersions incidentId={incidentId} />
    </aside>
    </div>
  </main>;
}
