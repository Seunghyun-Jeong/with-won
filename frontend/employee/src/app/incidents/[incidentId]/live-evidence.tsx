"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { documentTypeLabel, downloadEvidence, EmployeeApiError, employeeRequest, errorState } from "../../employee-service";
import type { ReviewData } from "../review-ui/live-analysis";
import css from "../review-ui/review.module.css";
import styles from "../../page.module.css";

type EvidenceFile = ReviewData["evidenceFiles"][number];
type Original = { url: string; type: string };

function OriginalView({ original, file }: { original: Original; file: EvidenceFile }) {
  if (original.type === "application/pdf") return <iframe src={original.url} title={file.fileName} className={css.originalFrame} />;
  if (original.type.startsWith("image/")) {
    // eslint-disable-next-line @next/next/no-img-element -- 로그인 토큰으로 받은 blob이라 next/image를 쓸 수 없다.
    return <img src={original.url} alt={file.fileName} className={css.originalImage} />;
  }
  if (original.type.startsWith("audio/")) return <audio src={original.url} controls />;
  return <p>이 형식은 화면에서 볼 수 없습니다. <a href={original.url} download={file.fileName}>내려받기</a></p>;
}

// 파일 하나의 원본을 받아 보여 준다. 증빙 표의 원본 보기와 신분증 대조가 같이 쓴다.
export function OriginalPane({ incidentId, file }: { incidentId: string; file: EvidenceFile }) {
  const router = useRouter();
  const [original, setOriginal] = useState<Original>();
  const [error, setError] = useState<string>();

  useEffect(() => {
    const controller = new AbortController();
    let url: string | undefined;
    downloadEvidence(incidentId, file.evidenceFileId, file.evidenceVersionId, controller.signal)
      .then((blob) => {
        url = URL.createObjectURL(blob);
        setOriginal({ url, type: blob.type || file.mimeType });
      })
      .catch((reason: unknown) => {
        if (controller.signal.aborted) return;
        if (reason instanceof EmployeeApiError && reason.status === 404) setError("원본 파일을 찾을 수 없습니다.");
        else if (reason instanceof EmployeeApiError && (reason.status === 401 || reason.status === 403)) router.replace(`/incidents/status?state=${errorState(reason)}`);
        else setError("원본을 불러오지 못했습니다.");
      });
    return () => {
      controller.abort();
      if (url) URL.revokeObjectURL(url);
    };
  }, [incidentId, file, router]);

  return error ? <p role="alert">{error}</p>
    : original ? <OriginalView original={original} file={file} />
      : <p role="status">원본을 불러오는 중입니다.</p>;
}

function EvidenceDialog({ title, subtitle, footer, onClose, children }: {
  title: string; subtitle?: string; footer: string; onClose: () => void; children: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);

  return <dialog ref={ref} className={`${css.dialog} ${css.dialogWide}`} aria-labelledby="evidence-dialog-title"
    onCancel={(event) => { event.preventDefault(); onClose(); }}>
    <header className={css.dialogHeader}>
      <div><div><h1 id="evidence-dialog-title">{title}</h1>{subtitle && <p>{subtitle}</p>}</div></div>
      <button type="button" className={styles.button} onClick={onClose}>닫기</button>
    </header>
    {children}
    <footer className={css.dialogFooter}><p>{footer}</p></footer>
  </dialog>;
}

function EvidenceModal({ incidentId, file, onClose }: { incidentId: string; file: EvidenceFile; onClose: () => void }) {
  return <EvidenceDialog title={file.fileName} subtitle={file.documentType ? documentTypeLabel(file.documentType) : "—"} footer="증빙자료 원본 열람" onClose={onClose}>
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
  return <EvidenceDialog title="신분증 대조" footer="증빙자료 원본 열람" onClose={onClose}>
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
        <td><button type="button" className={styles.button} onClick={() => setOpened(file)}>원본 보기</button></td>
      </tr>
    )) : <tr><td colSpan={3}>{files ? "표시할 증빙 자료가 없습니다." : "처리 중"}</td></tr>}
    {opened && <tr><td colSpan={3}><EvidenceModal key={opened.evidenceFileId} incidentId={incidentId} file={opened} onClose={() => setOpened(undefined)} /></td></tr>}
  </>;
}
