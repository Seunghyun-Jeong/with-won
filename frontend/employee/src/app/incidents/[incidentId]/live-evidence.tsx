"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { documentTypeLabel, downloadEvidence, EmployeeApiError, employeeRequest, errorState, isMaskedCopyNotReady } from "../../employee-service";
import type { ReviewData } from "../review-ui/live-analysis";
import { EvidenceDialog } from "../review-ui/evidence-dialog";
import css from "../review-ui/review.module.css";
import styles from "../../page.module.css";

type EvidenceFile = ReviewData["evidenceFiles"][number];
type Original = { url: string; type: string; text?: string };

function OriginalView({ original, file }: { original: Original; file: EvidenceFile }) {
  if (original.type === "application/pdf") return <iframe src={original.url} title={file.fileName} className={css.originalFrame} />;
  if (original.type.startsWith("image/")) {
    // eslint-disable-next-line @next/next/no-img-element -- 로그인 토큰으로 받은 blob이라 next/image를 쓸 수 없다.
    return <img src={original.url} alt={file.fileName} className={css.originalImage} />;
  }
  if (original.type.startsWith("text/plain")) return <pre className={css.originalText}>{original.text}</pre>;
  if (original.type.startsWith("audio/")) return <audio src={original.url} controls />;
  return <p>이 형식은 화면에서 볼 수 없습니다. <a href={original.url} download={file.fileName}>내려받기</a></p>;
}

// 파일 하나를 개인정보를 가린 사본으로 보여 준다. 증빙 표와 신분증 대조가 같이 쓴다.
// 원본 보는 화면은 직원 웹 담당과 정하기로 해서(12-08) 아직 없다. 서버는 original=true와 VIEW_ORIGINAL 기록을 이미 갖고 있다.
// 사본이 아직 없으면 원본으로 대신하지 않고 안내만 보인다.
export function OriginalPane({ incidentId, file }: { incidentId: string; file: EvidenceFile }) {
  const router = useRouter();
  const [original, setOriginal] = useState<Original>();
  const [error, setError] = useState<string>();

  useEffect(() => {
    const controller = new AbortController();
    let url: string | undefined;
    downloadEvidence(incidentId, file.evidenceFileId, file.evidenceVersionId, controller.signal)
      .then(async (blob) => {
        const type = blob.type || file.mimeType;
        const text = type.startsWith("text/plain") ? await blob.text() : undefined;
        if (controller.signal.aborted) return;
        url = URL.createObjectURL(blob);
        setOriginal({ url, type, text });
      })
      .catch((reason: unknown) => {
        if (controller.signal.aborted) return;
        if (isMaskedCopyNotReady(reason)) setError("마스킹 사본이 아직 없습니다.");
        else if (reason instanceof EmployeeApiError && reason.status === 404) setError("서류 파일을 찾을 수 없습니다.");
        else if (reason instanceof EmployeeApiError && (reason.status === 401 || reason.status === 403)) router.replace(`/incidents/status?state=${errorState(reason)}`);
        else setError("서류를 불러오지 못했습니다.");
      });
    return () => {
      controller.abort();
      if (url) URL.revokeObjectURL(url);
    };
  }, [incidentId, file, router]);

  return error ? <p role="alert">{error}</p>
    : original ? <OriginalView original={original} file={file} />
      : <p role="status">서류를 불러오는 중입니다.</p>;
}

function EvidenceModal({ incidentId, file, onClose }: { incidentId: string; file: EvidenceFile; onClose: () => void }) {
  return <EvidenceDialog title={file.fileName} subtitle={file.documentType ? documentTypeLabel(file.documentType) : "—"} footer="증빙자료 열람(개인정보를 가린 사본)" onClose={onClose}>
    <section className={css.dialogPanel}><OriginalPane incidentId={incidentId} file={file} /></section>
  </EvidenceDialog>;
}

const compareTypes = ["ID_CARD", "RELIEF_APPLICATION"];

// 같은 종류가 여러 개면 evidenceFileId가 가장 큰(가장 최근) 파일을 쓴다.
function latestOfType(files: EvidenceFile[], documentType: string) {
  return files.filter((file) => file.documentType === documentType)
    .reduce<EvidenceFile | undefined>((latest, file) => !latest || file.evidenceFileId > latest.evidenceFileId ? file : latest, undefined);
}

export function LiveIdentityCompare({ incidentId, onClose }: { incidentId: string; onClose: () => void }) {
  const [files, setFiles] = useState<EvidenceFile[]>();
  const router = useRouter();
  useEffect(() => {
    const controller = new AbortController();
    employeeRequest<Pick<ReviewData, "evidenceFiles">>(
      `employee/incidents/${encodeURIComponent(incidentId)}/review-data`, { signal: controller.signal },
    ).then(({ evidenceFiles }) => setFiles(evidenceFiles))
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        router.replace(`/incidents/status?state=${errorState(error)}`);
      });
    return () => controller.abort();
  }, [incidentId, router]);
  return <EvidenceDialog title="신분증 대조" footer="증빙자료 열람(개인정보를 가린 사본)" onClose={onClose}>
    {files ? <div className={css.compareGrid}>
      {compareTypes.map((documentType) => {
        const file = latestOfType(files, documentType);
        return <section key={documentType} className={css.dialogPanel}>
          <h2>{documentTypeLabel(documentType)}</h2>
          {file ? <><p>{file.fileName}</p><OriginalPane incidentId={incidentId} file={file} /></> : <p>제출되지 않은 서류입니다.</p>}
        </section>;
      })}
    </div> : <section className={css.dialogPanel}><p role="status">서류 목록을 불러오는 중입니다.</p></section>}
  </EvidenceDialog>;
}

export function LiveEvidence({ incidentId }: { incidentId: string }) {
  const [files, setFiles] = useState<EvidenceFile[]>();
  const [opened, setOpened] = useState<EvidenceFile>();
  const router = useRouter();
  useEffect(() => {
    const controller = new AbortController();
    employeeRequest<Pick<ReviewData, "evidenceFiles">>(
      `employee/incidents/${encodeURIComponent(incidentId)}/review-data`, { signal: controller.signal },
    ).then(({ evidenceFiles }) => setFiles(evidenceFiles))
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        router.replace(`/incidents/status?state=${errorState(error)}`);
      });
    return () => controller.abort();
  }, [incidentId, router]);
  return <>
    {files?.length ? files.map((file) => (
      <tr key={file.evidenceFileId}>
        <th>{file.documentType ? documentTypeLabel(file.documentType) : "—"}</th><td>{file.fileName}</td>
        <td><button type="button" className={styles.button} onClick={() => setOpened(file)}>서류 보기</button></td>
      </tr>
    )) : <tr><td colSpan={3}>{files ? "표시할 증빙 자료가 없습니다." : "처리 중"}</td></tr>}
    {opened && <tr><td colSpan={3}><EvidenceModal key={opened.evidenceFileId} incidentId={incidentId} file={opened} onClose={() => setOpened(undefined)} /></td></tr>}
  </>;
}
