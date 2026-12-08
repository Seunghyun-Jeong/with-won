"use client";

import { useEffect, useRef, useState } from "react";
import {
  downloadEvidence, downloadEvidencePage, getEvidenceLines, isMaskedCopyNotReady,
  type EvidenceCheck, type EvidenceLines,
} from "../../employee-service";
import css from "./review.module.css";

type Line = EvidenceLines["lines"][number];
type Ref = NonNullable<EvidenceCheck["evidence"]>[number];

const noLocation = "원본 위치 없음";
const failed = "원본 위치를 불러오지 못했습니다.";
const noMaskedCopy = "마스킹 사본이 아직 없습니다.";

// 한 쪽(이미지 서류는 사본 한 장)을 폭 맞춤으로 그리고 근거 줄을 반투명 사각형으로 강조한다.
// 고정 높이 상자 안에서 첫 강조 줄이 보이게 스크롤한다.
// page가 null이면 PDF가 아닌 이미지 서류라 사본 그림을 그대로 쓴다. 사본이 없으면 원본으로 대신하지 않고 안내만 보인다.
function PagePreview({ incidentId, evidenceFileId, evidenceVersionId, page, lines }: {
  incidentId: string; evidenceFileId: number; evidenceVersionId: number; page: number | null; lines: Line[];
}) {
  const [url, setUrl] = useState<string>();
  const [error, setError] = useState<string>();
  const boxRef = useRef<HTMLSpanElement>(null);

  useEffect(() => {
    const controller = new AbortController();
    let objectUrl: string | undefined;
    (page === null ? downloadEvidence(incidentId, evidenceFileId, evidenceVersionId, controller.signal)
      : downloadEvidencePage(incidentId, evidenceVersionId, page, controller.signal))
      .then((blob) => setUrl(objectUrl = URL.createObjectURL(blob)))
      .catch((reason: unknown) => { if (!controller.signal.aborted) setError(isMaskedCopyNotReady(reason) ? noMaskedCopy : failed); });
    return () => {
      controller.abort();
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [incidentId, evidenceFileId, evidenceVersionId, page]);

  const scrollToFirst = () => {
    const box = boxRef.current;
    const image = box?.querySelector("img");
    if (!box || !image) return;
    const top = Math.min(...lines.map(({ bbox }) => bbox.y));
    box.scrollTop = Math.max(0, top * image.clientHeight - 24);
  };

  if (error) return <span role="alert">{error}</span>;
  if (!url) return <span role="status">서류를 불러오는 중입니다.</span>;
  return <span ref={boxRef} className={css.linePreview}>
    <span className={css.linePreviewPage}>
      {/* eslint-disable-next-line @next/next/no-img-element -- 로그인 토큰으로 받은 blob이라 next/image를 쓸 수 없다. */}
      <img src={url} alt="근거 줄이 표시된 서류" onLoad={scrollToFirst} />
      {lines.map(({ seq, bbox }) => <span key={seq} className={css.lineHighlight}
        style={{ left: `${bbox.x * 100}%`, top: `${bbox.y * 100}%`, width: `${bbox.w * 100}%`, height: `${bbox.h * 100}%` }} />)}
    </span>
  </span>;
}

function VersionPreview({ incidentId, evidenceVersionId, seqs }: { incidentId: string; evidenceVersionId: number; seqs: number[] }) {
  // 부모가 다시 그릴 때마다 새 배열이 와서, 값이 같으면 다시 불러오지 않도록 문자열 키로 비교한다.
  const seqKey = seqs.join(",");
  const [result, setResult] = useState<EvidenceLines>();
  const [error, setError] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    getEvidenceLines(incidentId, evidenceVersionId, seqKey.split(",").map(Number), controller.signal)
      .then(setResult)
      .catch(() => { if (!controller.signal.aborted) setError(true); });
    return () => controller.abort();
  }, [incidentId, evidenceVersionId, seqKey]);

  if (error) return <span role="alert">{failed}</span>;
  if (!result) return <span role="status">원본 위치를 불러오는 중입니다.</span>;
  const pages = [...new Set(result.lines.map(({ page }) => page))].sort((a, b) => a - b);
  const missing = seqs.some((seq) => !result.lines.some((line) => line.seq === seq));
  const isPdf = result.mimeType === "application/pdf";
  return <>
    {pages.map((page) => <PagePreview key={page} incidentId={incidentId} evidenceFileId={result.evidenceFileId}
      evidenceVersionId={evidenceVersionId} page={isPdf ? page : null} lines={result.lines.filter((line) => line.page === page)} />)}
    {missing && <span>{noLocation}</span>}
  </>;
}

// 팝업을 열 때만 그려지므로 서류 그림은 그때만 불러온다. 서류 버전마다 하나씩, 위치를 알 수 없는 근거는 문구만 둔다.
// size="large"는 모달용으로 쪽 상자 높이 제한을 팝업보다 크게 잡는다.
export function EvidencePreviews({ incidentId, evidence, size }: { incidentId: string; evidence: Ref[]; size?: "large" }) {
  const bySeqs = new Map<number, number[]>();
  for (const { evidenceVersionId, seq } of evidence) {
    if (evidenceVersionId !== null && seq !== null) bySeqs.set(evidenceVersionId, [...bySeqs.get(evidenceVersionId) ?? [], seq]);
  }
  const hasUnlocated = evidence.some(({ evidenceVersionId, seq }) => evidenceVersionId === null || seq === null);
  return <span className={`${css.checkPreviews} ${size === "large" ? css.checkPreviewsLarge : ""}`}>
    {[...bySeqs].map(([versionId, seqs]) => <VersionPreview key={versionId} incidentId={incidentId} evidenceVersionId={versionId} seqs={seqs} />)}
    {hasUnlocated && <span>{noLocation}</span>}
  </span>;
}
