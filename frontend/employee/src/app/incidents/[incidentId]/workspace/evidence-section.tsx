"use client";

import { useState } from "react";
import { documentTypeLabel } from "../../../employee-service";
import { OriginalPane } from "../live-evidence";
import { CustomerConfirmationPanel } from "./customer-confirmation";
import { PageTitle, type CaseData } from "./workspace-shared";
import css from "./case-workspace.module.css";

const requiredDocuments = [
  { type: "RELIEF_APPLICATION", label: "피해구제신청서" },
  { type: "INCIDENT_CONFIRMATION", label: "사건사고사실확인원" },
  { type: "ID_CARD", label: "신분증 사본" },
] as const;

// 직원이 고객이 낸 서류를 개인정보를 가린 사본으로 확인하는 화면이다. AI 분류·불일치 검토와 보완 요청은 각자의 메뉴(AI 분석 종합, 보완 요청)에서 다룬다.
export function EvidenceSection({ data }: { data: CaseData }) {
  const { incidentId, documents, analysisError } = data;
  const files = documents?.evidenceFiles ?? [];
  const [selectedId, setSelectedId] = useState<number>();
  const selected = files.find((file) => file.evidenceFileId === selectedId) ?? files[0];

  return <>
    <PageTitle title="증빙자료 검토" description="고객이 제출한 서류를 개인정보를 가린 사본으로 확인합니다." />
    <section className={css.card}>
      <div className={css.cardHead}>
        <div>
          <h2>제출 자료</h2>
          <p>제출 자료 {files.length}개</p>
        </div>
      </div>
      <div className={css.docCards}>
        {requiredDocuments.map((doc) => {
          const submitted = files.some((file) => file.documentType === doc.type);
          return <div key={doc.type} className={css.docCard}>{doc.label}
            <span data-tone={submitted ? "green" : "amber"}>{submitted ? "제출" : "미제출"}</span></div>;
        })}
      </div>
      {analysisError ? <p role="alert">{analysisError}</p> : !documents ? <p role="status">증빙 자료를 불러오는 중입니다.</p>
        : files.length === 0 ? <p className={css.note}>제출된 증빙 자료가 없습니다.</p>
          : <div className={css.evidenceGrid}>
            <div className={css.fileList}>
              <p>자료 목록</p>
              {files.map((file) => <button key={file.evidenceFileId} type="button"
                aria-pressed={file.evidenceFileId === selected?.evidenceFileId} onClick={() => setSelectedId(file.evidenceFileId)}>
                <span>▤ {file.documentType ? documentTypeLabel(file.documentType) : "미분류 증빙"}</span>
              </button>)}
            </div>
            <div className={css.viewer}>
              {/* 보이는 파일은 원본이 아니라 서버가 만든 사본(형식도 원본과 다를 수 있음)이라 원본 mime 대신 사본임을 적는다. */}
              <header><span>{selected?.fileName}</span><span>개인정보 가린 사본</span></header>
              {selected && <OriginalPane key={`${selected.evidenceFileId}-${selected.evidenceVersionId}`} incidentId={incidentId} file={selected} />}
            </div>
          </div>}
      {selected && requiredDocuments.some((doc) => doc.type === selected.documentType)
        && <CustomerConfirmationPanel confirmation={selected.customerConfirmation} />}
    </section>
  </>;
}
