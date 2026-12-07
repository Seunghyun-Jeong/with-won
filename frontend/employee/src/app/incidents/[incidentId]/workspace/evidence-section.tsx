"use client";

import { useState } from "react";
import { documentTypeLabel, saveReviewAction, type ReviewActionBody } from "../../../employee-service";
import { ClassificationRow, DiscrepancyRow, type SaveBody } from "../../review-ui/live-review-actions";
import { LiveIdentityCompare, OriginalPane } from "../live-evidence";
import { applicationOf, Badge, Message, PageTitle, shortWon, useMutation, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";

const requiredDocuments = [
  { type: "RELIEF_APPLICATION", label: "피해구제신청서" },
  { type: "INCIDENT_CONFIRMATION", label: "사건사고사실확인원" },
  { type: "ID_CARD", label: "신분증 사본" },
] as const;
const sourceLabels: Record<string, string> = { CUSTOMER: "고객 업로드", EMPLOYEE: "담당자 확정", AI: "AI 분류" };

export function EvidenceSection({ data }: { data: CaseData }) {
  const { incidentId, summary, analysis, documents, analysisError } = data;
  const canEdit = summary.permissions.canEdit;
  const files = documents?.evidenceFiles ?? [];
  const [selectedId, setSelectedId] = useState<number>();
  const [showDiscrepancies, setShowDiscrepancies] = useState(false);
  const [identityOpen, setIdentityOpen] = useState(false);
  const { busy, message, run } = useMutation(data.reload);
  const selected = files.find((file) => file.evidenceFileId === selectedId) ?? files[0];
  const suggestion = documents?.classifications.find((item) => item.evidenceFileId === selected?.evidenceFileId);
  const openDiscrepancies = analysis?.discrepancies.filter((item) => item.reviewStatus === "OPEN") ?? [];
  const compensation = applicationOf(summary, "COMPENSATION");
  const procedure = [applicationOf(summary, "REFUND") && "환급", compensation && "자율배상"].filter(Boolean).join(" · ") || "—";

  async function save(body: SaveBody, done: string) {
    const saved = await run(() => saveReviewAction(incidentId, { ...body, version: summary.version } as ReviewActionBody), done);
    if (saved) data.reload();
    return saved;
  }

  return <>
    <PageTitle title="증빙자료 및 서류 검토" core description="AI가 분류한 정보와 실제 원본을 나란히 검토합니다." />
    <Message message={message} />
    <section className={css.card}>
      <div className={css.cardHead}>
        <div>
          <h2>증빙자료 검토</h2>
          <p>제출 자료 {files.length}개 · 확인 필요 불일치 {openDiscrepancies.length}개</p>
        </div>
        <button type="button" className={`${css.secondary} ${css.small}`} onClick={() => setIdentityOpen(true)}>신분증 대조</button>
      </div>
      <div className={css.docCards}>
        {requiredDocuments.map((doc) => {
          const submitted = files.some((file) => file.documentType === doc.type);
          return <div key={doc.type} className={css.docCard}>{doc.label}
            <span data-tone={submitted ? "green" : "amber"}>{submitted ? "제출" : "미제출 · 보완 필요"}</span></div>;
        })}
      </div>
      {analysisError ? <p role="alert">{analysisError}</p> : !documents ? <p role="status">증빙 자료를 불러오는 중입니다.</p>
        : files.length === 0 ? <p className={css.note}>제출된 증빙 자료가 없습니다.</p>
          : <div className={css.evidenceGrid}>
            <div className={css.fileList}>
              <p>자료 목록</p>
              {files.map((file) => {
                const pending = documents.classifications.some((item) => item.evidenceFileId === file.evidenceFileId && !item.decided);
                return <button key={file.evidenceFileId} type="button" aria-pressed={file.evidenceFileId === selected?.evidenceFileId}
                  onClick={() => setSelectedId(file.evidenceFileId)}>
                  <span>▤ {file.documentType ? documentTypeLabel(file.documentType) : "미분류 증빙"}</span>
                  {pending && <Badge tone="amber">분류 확인</Badge>}
                </button>;
              })}
            </div>
            <div className={css.viewer}>
              <header><span>원본 문서 · {selected?.fileName}</span><span>{selected?.mimeType}</span></header>
              {selected && <OriginalPane key={`${selected.evidenceFileId}-${selected.evidenceVersionId}`} incidentId={incidentId} file={selected} />}
            </div>
            <div className={css.extract}>
              <h3>✦ AI 분류 정보</h3>
              <dl>
                <dt>서류 종류</dt><dd>{selected?.documentType ? documentTypeLabel(selected.documentType) : "미분류"}</dd>
                <dt>분류 출처</dt><dd>{selected?.classificationSource ? sourceLabels[selected.classificationSource] ?? selected.classificationSource : "—"}</dd>
                {suggestion && <><dt>AI 분류 제안</dt><dd>{documentTypeLabel(suggestion.suggestedType)}</dd></>}
                <dt>신고 피해액</dt><dd>{summary.damageSummary ? shortWon(summary.damageSummary.claimedAmount) : "—"}</dd>
                <dt>신청 절차</dt><dd>{procedure}</dd>
              </dl>
              {selected && canEdit && <ClassificationRow key={`${selected.evidenceFileId}-${selected.documentType}`} file={selected} suggestion={suggestion}
                canEdit busy={busy} onSave={(body) => save(body, "서류 분류를 변경했습니다.")} />}
              <button type="button" className={css.secondary} onClick={() => setShowDiscrepancies((value) => !value)}>
                불일치 검토{openDiscrepancies.length ? ` (${openDiscrepancies.length})` : ""}</button>
              {canEdit && <button type="button" className={css.primary} onClick={data.openSupplement}>보완 요청 작성</button>}
            </div>
          </div>}
    </section>
    {showDiscrepancies && <section className={css.card}>
      <h2 className={css.sectionTitle}>증빙 불일치 검토</h2>
      {(analysis?.discrepancies ?? []).length === 0 ? <p className={css.note}>AI가 찾은 불일치가 없습니다.</p>
        : analysis!.discrepancies.map((item) => <DiscrepancyRow key={`${item.discrepancyId}-${item.reviewStatus}-${item.confirmedValue}`} item={item}
          canEdit={canEdit} busy={busy} onSave={(body) => save(body, "불일치 값을 확정했습니다.")} />)}
    </section>}
    <p className={css.note}>좌측 문서 목록 / 중앙 원본 뷰어 / 우측 AI 분류 정보의 3단 구조입니다. 직원은 원본을 근거로 검토합니다.</p>
    {identityOpen && <LiveIdentityCompare incidentId={incidentId} onClose={() => setIdentityOpen(false)} />}
  </>;
}
