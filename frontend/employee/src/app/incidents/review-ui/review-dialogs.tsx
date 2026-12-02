"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import { analysisHref, type AnalysisScreen, type DialogScreen } from "../../analysis-routes";
import { supplementHref } from "../../supplement-routes";
import styles from "../../page.module.css";
import { ReviewIcon, Tag } from "./review-shared";
import { saveReviewValue, useReviewValue } from "./review-session";
import css from "./review.module.css";

function Dialog({ title, subtitle, icon, kind, closeTo, footer, children, wide = false }: {
  title: string; subtitle: string; icon?: "document" | "image" | "audio"; kind?: string;
  closeTo: string; footer?: ReactNode; children: ReactNode; wide?: boolean;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const router = useRouter();
  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    dialog?.focus({ preventScroll: true });
    return () => dialog?.close();
  }, []);

  return <dialog ref={ref} className={`${css.dialog} ${wide ? css.dialogWide : ""}`} aria-labelledby="review-dialog-title"
    onCancel={(event) => { event.preventDefault(); router.push(closeTo); }}>
    <header className={css.dialogHeader}>
      <div>{icon && <ReviewIcon name={icon} />}
        <div><h1 id="review-dialog-title">{title}</h1><p>{subtitle}</p></div>
        {kind && <Tag>{kind}</Tag>}
      </div>
      <Link href={closeTo} className={styles.button} aria-label="창 닫기"><ReviewIcon name="close" />닫기</Link>
    </header>
    {children}
    <footer className={css.dialogFooter}>
      <p>사건 RF-2026-0125 · {icon ? "증빙자료 원본 열람" : "직원 전용"}</p>
      {footer ?? <Link href={closeTo} className={styles.button}>닫기</Link>}
    </footer>
  </dialog>;
}

export function MemoContent({ incidentId }: { incidentId: string }) {
  const [text, setText] = useState("");
  const stored = useReviewValue(incidentId, "memo");
  const notes: { text: string; time: string }[] = stored ? JSON.parse(stored) : [];

  function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!text.trim()) return;
    const time = new Intl.DateTimeFormat("ko-KR", { month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", hour12: false, timeZone: "Asia/Seoul" }).format(new Date());
    saveReviewValue(incidentId, "memo", JSON.stringify([{ text: text.trim(), time }, ...notes]));
    setText("");
  }

  return <div className={css.memoGrid}>
    <form className={css.dialogPanel} onSubmit={save}>
      <h2>메모 작성</h2>
      <textarea aria-label="메모 작성" required value={text} onChange={(event) => setText(event.target.value)}
        placeholder="검토 의견과 다음 확인 사항을 작성해 주세요." />
      <div className={css.rowBetween}><small>내부 검토용 메모</small><button className={styles.primary}>메모 저장</button></div>
    </form>
    <section className={css.dialogPanel}>
      <div className={css.rowBetween}><h2>메모 이력</h2><Tag>{notes.length + 1}건</Tag></div>
      {[...notes, { text: "실제 거래 로그를 받아 확인할 예정입니다.", time: "12.07 15:45" }].map(({ text, time }, index) => (
        <div className={css.memoRecord} key={`${time}-${index}`}><div className={css.rowBetween}><p>김다은</p><strong>{time}</strong></div><div>{text}</div></div>
      ))}
    </section>
  </div>;
}

const waveHeights = [9, 35, 12, 66, 71, 27, 60, 44, 42, 54, 17, 57, 48, 53, 9, 42, 26, 24, 36, 62, 39, 30, 35, 54, 24, 71, 69, 18, 44, 21, 12, 17, 36, 69, 53, 51, 63, 26, 66, 57, 62, 18, 51, 35, 33, 45, 71, 48, 39, 44, 63, 33, 17, 15, 27, 53, 30, 21, 26, 45, 15];

function AudioPreview() {
  const [time, setTime] = useState(134);
  const [playing, setPlaying] = useState(false);
  const [speed, setSpeed] = useState(1);
  const format = (seconds: number) => [Math.floor(seconds / 60), seconds % 60].map((n) => String(n).padStart(2, "0")).join(":");
  useEffect(() => {
    if (!playing || time === 276) return;
    const timer = setTimeout(() => setTime(time + 1), 1000 / speed);
    return () => clearTimeout(timer);
  }, [playing, speed, time]);
  return <>
    <div className={css.rowBetween}><strong>통화 녹음</strong><Tag>{format(time)} / 04:36</Tag></div>
    <div className={css.wave}>
      {waveHeights.map((height, index) => <i key={index} style={{ height }} data-played={index < Math.floor(time / 276 * waveHeights.length) || undefined} />)}
      <input aria-label="녹음 재생 위치" type="range" min="0" max="276" value={time} onChange={(event) => setTime(Number(event.target.value))} />
    </div>
    <div className={css.rowBetween}><small>00:00</small><button type="button" className={css.inlineLink} onClick={() => setTime(134)}>02:14 · 근거 위치</button><small>04:36</small></div>
    <div className={css.rowBetween}>
      <button className={styles.primary} type="button" onClick={() => { if (time === 276) setTime(0); setPlaying(!playing || time === 276); }}>
        <ReviewIcon name="play" />{playing && time < 276 ? "일시정지" : "재생"}
      </button>
      <button className={css.inlineLink} aria-label="재생 속도" type="button" onClick={() => setSpeed(speed === 2 ? 1 : speed + 0.5)}>{speed}×</button>
    </div>
    <div className={css.highlight}><strong>근거 구간 02:14–02:26</strong><p>송금 요청이 언급된 대화 구간</p></div>
  </>;
}

function DocumentLines({ rows }: { rows: readonly (readonly [string, string])[] }) {
  return <dl className={css.documentLines}>
    {rows.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}
  </dl>;
}

const original = {
  pdf: { file: "확인원_01.pdf", kind: "PDF", icon: "document", heading: "PDF 문서", side: "추출 텍스트",
    notes: ["사건사고사실확인원", "신고인 이○○", "통화 후 안내받은 계좌로", "이체했다고 진술했습니다."] },
  transfer: { file: "이체내역_03.png", kind: "이미지", icon: "image", heading: "이미지 미리보기", side: "강조된 근거",
    notes: ["거래번호 TR-002", "은행 기록 11:47", "대화 캡처 11:42"] },
  chat: { file: "대화캡처_02.png", kind: "이미지", icon: "image", heading: "이미지 미리보기", side: "강조된 근거",
    notes: ["대화 캡처 11:42", "은행 기록 11:47", "메시지 시각과 원장 처리 시각이 5분 차이 납니다."] },
  audio: { file: "통화녹음_01.mp3", kind: "녹음", icon: "audio", heading: "통화 녹음", side: "통화 기록",
    notes: ["구간 02:14–02:26", "송금 요청이 언급된 부분을", "재생 위치에 표시합니다."] },
} as const;

function OriginalPreview({ screen }: { screen: "pdf" | "transfer" | "chat" }) {
  if (screen === "pdf") return <>
    <div className={css.documentTitle}><h2>사건사고사실확인원</h2><small>1 / 1</small></div>
    <DocumentLines rows={[["문서 번호", "예시 제 2026-0125 호"], ["신고인", "이○○"], ["사건 구분", "전기통신금융사기 신고"]]} />
    <div className={css.highlight}><strong>신고 내용</strong><p>통화 후 안내받은 계좌로 이체했다고 진술</p></div>
    <p className={css.documentDate}>2026.11.23 · 시연용 문서</p>
  </>;
  if (screen === "transfer") return <>
    <div className={css.documentTitle}><h2>이체확인증</h2></div>
    <DocumentLines rows={[["거래번호", "TR-002"], ["이체 금액", "600,000원"]]} />
    <div className={`${css.highlight} ${css.rowBetween}`}><span>이체 시각</span><strong>11:47</strong></div>
    <DocumentLines rows={[["수취 계좌", "**** 5678"]]} />
    <small>시연용 거래 자료</small>
  </>;
  return <>
    <div className={css.documentTitle}><h2>대화 캡처</h2></div>
    <small>11:40 · 수신</small><div className={css.message}>송금 요청 메시지를 받았습니다.</div>
    <small>11:42 · 발신</small><div className={css.highlight}>이체했다고 답변한 메시지</div>
    <small>시연용 대화 이미지</small>
  </>;
}

function IdentityReview({ incidentId, application }: { incidentId: string; application: boolean }) {
  return <>
    <div className={css.smallActions}>
      <Link className={application ? styles.button : styles.primary} href={analysisHref(incidentId, "identity")}>신분증</Link>
      <Link className={application ? styles.primary : styles.button} href={analysisHref(incidentId, "application")}>신청 정보</Link>
    </div>
    <div className={css.identityGrid}>
      <section className={`${css.dialogPanel} ${css.bluePanel}`}>
        <div className={css.rowBetween}><strong>{application ? "신청 정보" : "신분증_01.png"}</strong><Tag>{application ? "읽기 전용" : "이미지"}</Tag></div>
        <div className={css.documentStage}><div className={css.identityDocument} data-application={application || undefined}>
          <div className={css.documentTitle}><h2>{application ? "신청 정보" : "신분증"}</h2><Tag>시연용 · 마스킹</Tag></div>
          <div className={css.identityFields}>
            {!application && <div className={css.message}>사진<br />마스킹</div>}
            <DocumentLines rows={application ? [["신청인", "김○○"], ["로그인 고객", "김○○"], ["생년월일", "19**.**.**"], ["신청 유형", "본인"]]
              : [["피해자 성명", "김○○"], ["생년월일", "19**.**.**"], ["문서 식별값", "******-*******"]]} />
          </div>
        </div></div>
      </section>
      <section className={css.dialogPanel}>
        <h2>신청 정보와 신분증 대조</h2><DocumentLines rows={[["신청인 이름", "김○○"], ["피해자", "김○○"]]} />
        <Tag tone="amber">식별 정보 대조 필요</Tag>
        <strong className={css.blockLabel}>담당자 확인 사유</strong>
        <p className={css.message}>성명과 생년월일의 대조 결과를 검토</p>
        <div className={css.smallActions}><Link className={styles.button} href={supplementHref(incidentId)}>보완 요청</Link>
          <Link className={styles.primary} href={analysisHref(incidentId, "discrepancy")}>불일치 검토</Link></div>
      </section>
    </div>
  </>;
}

const choices = [["은행 기록 채택", "11:47"], ["고객 증빙 채택", "11:42"], ["추가 확인", "보완 요청"]] as const;

function Discrepancy({ incidentId, highlighted, closeTo }: { incidentId: string; highlighted: boolean; closeTo: string }) {
  const choice = useReviewValue(incidentId, "discrepancy-choice");
  const draftReason = useReviewValue(incidentId, "discrepancy-draft");
  const [reason, setReason] = useState<string>();
  const selected = Number(choice || "0");
  const router = useRouter();
  const toggle = analysisHref(incidentId, highlighted ? "discrepancy-plain" : "discrepancy");
  function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const value = (reason ?? draftReason).trim();
    if (!value) return;
    saveReviewValue(incidentId, "discrepancy-result", `${choices[selected][0]} · ${value}`);
    saveReviewValue(incidentId, "discrepancy-draft", "");
    router.push(closeTo);
  }

  return <Dialog title="증빙 불일치 검토" subtitle="고객 증빙과 은행 기록을 나란히 대조합니다." wide closeTo={closeTo}
    footer={<div className={css.smallActions}><Link className={styles.button} href={closeTo}>취소</Link><button form="discrepancy-review" className={styles.primary}>검토 결과 저장</button></div>}>
    <div className={css.rowBetween}>
      <strong className={css.inlineGroup}><Tag tone="amber">시각 불일치</Tag> 거래 TR-002</strong>
      <Link className={css.switchLink} href={toggle} role="switch" aria-checked={highlighted}
        onClick={() => saveReviewValue(incidentId, "discrepancy-draft", reason ?? draftReason)}>
        근거 강조 {highlighted ? "켜짐" : "꺼짐"} <span />
      </Link>
    </div>
    <div className={css.discrepancyGrid}>
      {[
        ["대화캡처_02.png", "고객 증빙", "대화 캡처", "발신 메시지", "11:42 · 이체했다고 답변"],
        ["이체내역_03.png", "은행 기록", "이체확인증", "이체 600,000원 · 계좌 끝자리 5678", "11:47 · 은행 거래 시각"],
      ].map(([file, tag, title, context, value]) => <section className={`${css.dialogPanel} ${css.bluePanel}`} key={file}>
        <div className={css.rowBetween}><strong>{file}</strong><Tag>{tag}</Tag></div>
        <div className={css.discrepancyDoc}>
          <div className={css.documentTitle}><h2>{title}</h2></div><p>{context}</p>
          <div className={highlighted ? css.highlight : css.message}><strong>{value}</strong></div><small>시연용 원본 이미지</small>
        </div>
      </section>)}
    </div>
    <form className={`${css.dialogPanel} ${css.bluePanel}`} id="discrepancy-review" onSubmit={save}>
      <div className={css.rowBetween}><div className={css.smallActions}><strong>담당자 판단 <small>필수</small></strong>
        {choices.map(([label, value], index) => <button key={label} type="button" aria-pressed={index === selected}
          className={index === selected ? styles.primary : styles.button} onClick={() => saveReviewValue(incidentId, "discrepancy-choice", String(index))}>
          {index === selected && <ReviewIcon name="checked" />}{label} <small>{value}</small></button>)}</div><Tag tone="amber">5분 차이</Tag></div>
      <label className={css.blockLabel}>판단 사유 (필수)<input autoComplete="off" required value={reason ?? draftReason}
        onChange={(event) => setReason(event.target.value)} placeholder="채택할 값과 원본에서 확인한 근거를 입력해 주세요." /></label>
    </form>
  </Dialog>;
}

export function ReviewDialog({ incidentId, screen, from }: { incidentId: string; screen: DialogScreen; from?: AnalysisScreen }) {
  const closeTo = from ? analysisHref(incidentId, from) : `/incidents/${encodeURIComponent(incidentId)}`;
  if (screen === "discrepancy" || screen === "discrepancy-plain") return <Discrepancy incidentId={incidentId} highlighted={screen === "discrepancy"} closeTo={closeTo} />;
  if (screen === "memo") return <Dialog title="담당자 메모" subtitle="내부 검토 의견과 이전 메모" closeTo={closeTo} wide><MemoContent incidentId={incidentId} /></Dialog>;
  if (screen === "identity" || screen === "application") return <Dialog title="본인 신분증 대조" subtitle="본인 신청 · 신청인 김○○" closeTo={closeTo} wide>
    <IdentityReview incidentId={incidentId} application={screen === "application"} />
  </Dialog>;
  const document = original[screen];
  return <Dialog title="원본 보기" subtitle={document.file} icon={document.icon} kind={document.kind} closeTo={closeTo}>
    <div className={css.originalGrid}>
      <section className={`${css.dialogPanel} ${css.bluePanel}`}>
        {screen === "audio" ? <AudioPreview /> : <>
          <div className={css.rowBetween}><strong>{document.heading}</strong><div className={css.inlineGroup}>{screen === "pdf" && <Tag>1 / 1 페이지</Tag>}<Tag>100%</Tag></div></div>
          <div className={css.documentStage}><div className={css.document} data-document={screen}><OriginalPreview screen={screen} /></div></div>
        </>}
      </section>
      <aside className={css.dialogPanel}><h2>{document.side}</h2>{document.notes.map((line) => <p key={line}>{line}</p>)}<Tag tone="neutral">시연용 예시</Tag></aside>
    </div>
  </Dialog>;
}
