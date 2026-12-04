"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { downloadEvidence, EmployeeApiError, employeeRequest, errorState } from "../../employee-service";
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

function EvidenceModal({ incidentId, file, onClose }: { incidentId: string; file: EvidenceFile; onClose: () => void }) {
  const ref = useRef<HTMLDialogElement>(null);
  const router = useRouter();
  const [original, setOriginal] = useState<Original>();
  const [error, setError] = useState<string>();

  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);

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

  return <dialog ref={ref} className={`${css.dialog} ${css.dialogWide}`} aria-labelledby="evidence-dialog-title"
    onCancel={(event) => { event.preventDefault(); onClose(); }}>
    <header className={css.dialogHeader}>
      <div><div><h1 id="evidence-dialog-title">{file.fileName}</h1><p>{file.documentType ?? "—"}</p></div></div>
      <button type="button" className={styles.button} onClick={onClose}>닫기</button>
    </header>
    <section className={css.dialogPanel}>
      {error ? <p role="alert">{error}</p>
        : original ? <OriginalView original={original} file={file} />
          : <p role="status">원본을 불러오는 중입니다.</p>}
    </section>
    <footer className={css.dialogFooter}><p>증빙자료 원본 열람</p></footer>
  </dialog>;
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
        <th>{file.documentType ?? "—"}</th><td>{file.fileName}</td>
        <td><button type="button" className={styles.button} onClick={() => setOpened(file)}>원본 보기</button></td>
      </tr>
    )) : <tr><td colSpan={3}>{files ? "표시할 증빙 자료가 없습니다." : "처리 중"}</td></tr>}
    {opened && <tr><td colSpan={3}><EvidenceModal key={opened.evidenceFileId} incidentId={incidentId} file={opened} onClose={() => setOpened(undefined)} /></td></tr>}
  </>;
}
