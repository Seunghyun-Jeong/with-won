"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type FormEvent, type ReactNode } from "react";
import { caseReviewHref } from "../../case-review-routes";
import styles from "../../page.module.css";
import { refundReviewHref } from "../../refund-review-routes";
import { supplementHref, type SupplementScreen } from "../../supplement-routes";
import { saveReviewValue, useReviewValue } from "../review-ui/review-session";
import { CaseBanner, InfoCard, MoreActions, TextLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import css from "./supplement.module.css";

type Draft = {
  refund: boolean;
  compensation: boolean;
  material: string;
  reason: string;
  message: string;
  due: string;
  mode: "draft" | "manual";
};
type Stage = "waiting" | "reviewed" | "resumed";
type RequestRecord = { draft: Draft; stage: Stage };
type Row = readonly [string, string];

const defaultDraft: Draft = {
  refund: true,
  compensation: true,
  material: "이체확인증 원본",
  reason: "제출 자료에서 거래일 확인 불가",
  message: "거래일을 확인할 수 있는 이체확인증 원본을 제출해 주세요.",
  due: "2026-12-07",
  mode: "draft",
};
const compensationDraft: Draft = { ...defaultDraft, refund: false, due: "2026-12-11", mode: "manual" };
const primaryAction = `${styles.primary} ${css.primaryAction}`;
const formatDate = new Intl.DateTimeFormat("ko-KR", {
  year: "numeric", month: "2-digit", day: "2-digit", weekday: "short", timeZone: "UTC",
});

function dueLabel(draft: Draft) {
  const date = new Date(`${draft.due}T00:00:00Z`);
  if (Number.isNaN(date.getTime())) return "기한 미지정";
  return formatDate.format(date).replace(/\.\s*(?=\d)/g, ".").replace(/\.\s*\(/, " (");
}

function targets(draft: Draft, separator = "·") {
  return [draft.refund && "환급", draft.compensation && "자율배상"].filter(Boolean).join(separator);
}

function useSupplementValue<T>(incidentId: string, field: string): T | undefined {
  const value = useReviewValue(incidentId, `supplement.${field}`);
  try {
    return value ? JSON.parse(value) as T : undefined;
  } catch {
    return undefined;
  }
}

export function useSupplementRequest(incidentId: string, compensationOnly = false) {
  return useSupplementValue<RequestRecord>(incidentId, compensationOnly ? "compensation-request" : "request");
}

function saveSupplementValue(incidentId: string, field: string, value?: Draft | RequestRecord) {
  saveReviewValue(incidentId, `supplement.${field}`, value ? JSON.stringify(value) : "");
}

function Panel({ title, children }: { title: string; children: ReactNode }) {
  return <section className={`${work.panel} ${css.panel}`}><h2>{title}</h2>{children}</section>;
}

function Rows({ rows }: { rows: readonly Row[] }) {
  return rows.map(([label, description]) => <InfoCard key={label} label={label} description={description} />);
}

function Field({ title, children }: { title: string; children: ReactNode }) {
  return <label className={`${work.infoCard} ${css.field}`}><strong>{title}</strong>{children}</label>;
}

function ConfirmCard({ label, value, rows, tight }: { label: string; value: string; rows: Row[]; tight?: boolean }) {
  return <section className={css.confirmCard} data-tight={tight || undefined}>
    <div className={css.confirmEmphasis}><span>{label}</span><strong>{value}</strong></div>
    {rows.map(([name, text]) => <div key={name}><strong>{name}</strong><p>{text}</p></div>)}
  </section>;
}

export function SupplementWorkflow({ incidentId, screen }: { incidentId: string; screen: SupplementScreen }) {
  const router = useRouter();
  const [error, setError] = useState("");
  const commonDraft = useSupplementValue<Draft>(incidentId, "draft") ?? defaultDraft;
  const savedSoloDraft = useSupplementValue<Draft>(incidentId, "compensation-draft");
  const soloDraft = savedSoloDraft ?? compensationDraft;
  const commonRequest = useSupplementRequest(incidentId);
  const soloRequest = useSupplementRequest(incidentId, true);
  const solo = screen.startsWith("compensation-");
  const draft = solo ? soloDraft : commonDraft;
  const draftKey = solo ? "compensation-draft" : "draft";
  const requestKey = solo ? "compensation-request" : "request";
  const existing = solo ? soloRequest : commonRequest;
  const request = existing ?? { draft: solo ? compensationDraft : defaultDraft, stage: "waiting" as const };
  const requestDraft = request.draft;
  const href = (next: SupplementScreen) => supplementHref(incidentId, next);
  const detailHref = `/incidents/${encodeURIComponent(incidentId)}`;
  const detailLink = <TextLink href={detailHref}>사건 상세</TextLink>;
  const link = (next: SupplementScreen, label: string, primary = false) => primary
    ? <Link className={primaryAction} href={href(next)}>{label}</Link>
    : <TextLink href={href(next)}>{label}</TextLink>;
  const action = (label: string, run: () => void) => <button className={primaryAction} type="button" onClick={run}>{label}</button>;

  function update(patch: Partial<Draft>) {
    saveSupplementValue(incidentId, draftKey, { ...draft, ...patch });
    setError("");
  }

  function preview(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!validDraft()) {
      setError("대상 절차와 보완 자료, 사유, 안내문 및 제출 기한을 확인해 주세요.");
      return;
    }
    if (!solo && !draft.refund) {
      saveSupplementValue(incidentId, "compensation-draft", { ...draft, due: soloDraft.due, mode: "manual" });
      router.push(href("compensation-compose"));
      return;
    }
    router.push(href(solo ? "compensation-send-confirm" : "send-confirm"));
  }

  function validDraft() {
    return (draft.refund || draft.compensation) && [draft.material, draft.reason, draft.message, draft.due].every((field) => field.trim());
  }

  function send() {
    if (!validDraft() || (!solo && !draft.refund)) {
      router.replace(href(solo ? "compensation-compose" : "compose"));
      return;
    }
    saveSupplementValue(incidentId, requestKey, { draft, stage: "waiting" });
    saveSupplementValue(incidentId, draftKey);
    router.push(href(solo ? "compensation-sent" : "waiting"));
  }

  function receive() {
    saveSupplementValue(incidentId, requestKey, { ...request, stage: "reviewed" });
    router.push(href(solo ? "compensation-review" : "history"));
  }

  function selectCompensation() {
    if (!savedSoloDraft) {
      saveSupplementValue(incidentId, "compensation-draft", {
        ...commonDraft, refund: false, compensation: true, due: compensationDraft.due, mode: "manual",
      });
    }
    router.push(href("compensation-compose"));
  }

  function page(trail: string, title: string, description: string, body: ReactNode, actions: ReactNode, note?: string) {
    return <main className={`${styles.main} ${work.compactPage} ${css.page}`} data-confirm={note ? true : undefined} data-supplement-compose={screen === "compose" || undefined}>
      <WorkspaceTitle trail={<span className={css.trail}>{trail}</span>} title={title} description={description} />
      <CaseBanner subtitle="김○○ · 담당 직원 검토" />
      {body}
      {note && <p className={css.note}>{note}</p>}
      <div className={`${styles.actions} ${css.actions}`}>{actions}</div>
    </main>;
  }

  function columns(leftTitle: string, left: readonly Row[], rightTitle: string, right: readonly Row[]) {
    return <div className={work.columns}>
      <Panel title={leftTitle}><Rows rows={left} /></Panel>
      <Panel title={rightTitle}><Rows rows={right} /></Panel>
    </div>;
  }

  const historyTrail = "서류 보완 / 요청 및 답변 이력";
  const soloScope = `자율배상 · ${dueLabel(requestDraft)}`;
  const keepRefund: Row = ["환급", "기존 상태 유지"];
  const requestMaterial: Row = ["요청 자료", requestDraft.material];
  const evidenceName = requestDraft.material === defaultDraft.material ? "이체확인증" : requestDraft.material;
  const soloTargetAndDue: Row = ["대상 및 기한", soloScope];
  const draftTitle = "고객 안내문 미리보기";
  const sendLabel = "보완 요청 발송";

  switch (screen) {
    case "compose":
    case "compensation-compose":
      return page("서류 보완 / 요청 작성", solo ? "자율배상 보완 요청 작성" : "절차별 보완 요청 작성·발송",
        solo ? "자율배상 절차만 보완 대기로 전환됩니다." : "담당 직원이 AI 초안을 검토하거나 직접 작성하고 필요한 절차에 보완을 요청합니다.",
        <form id="supplement-draft" onSubmit={preview}>
          <div className={work.columns}>
            <Panel title="대상 및 제출 기한">
              <fieldset className={`${work.infoCard} ${css.scope}`} aria-labelledby="supplement-targets">
                <strong id="supplement-targets">{solo ? "대상 절차" : "대상 절차 · 눌러 선택 변경"}</strong>
                <div>
                  <label><input type="checkbox" checked={draft.refund} disabled={solo} onChange={(event) => update({ refund: event.target.checked })} />환급</label>
                  <label><input type="checkbox" checked={draft.compensation} disabled={solo} onChange={(event) => update({ compensation: event.target.checked })} />자율배상</label>
                </div>
              </fieldset>
              <Field title={solo ? "보완 자료" : "보완 대상 자료 · 필수"}>
                <input value={draft.material} onChange={(event) => update({ material: event.target.value })} required />
              </Field>
              <Field title="내부 보완 사유 · 필수">
                <textarea value={draft.reason} onChange={(event) => update({ reason: event.target.value })} rows={3} required />
              </Field>
              {solo ? <Field title="제출 기한 · 담당자 지정">
                <span className={css.dateField}>
                  <span aria-hidden="true">{dueLabel(draft)}</span>
                  <input aria-label="제출 기한 · 담당자 지정" type="date" value={draft.due} onChange={(event) => update({ due: event.target.value })} required />
                </span>
              </Field> : <InfoCard label="절차별 제출 기한" description="환급 포함 시 환급 제출 기한 · 자율배상 단독 시 담당자가 날짜 선택" />}
            </Panel>
            <Panel title={solo ? "직접 작성" : "고객 안내문"}>
              {!solo && <Field title="작성 방식">
                <select value={draft.mode} onChange={(event) => update({ mode: event.target.value === "manual" ? "manual" : "draft" })}>
                  <option value="draft">AI 초안 검토 / 직접 작성</option>
                  <option value="manual">직접 작성</option>
                </select>
              </Field>}
              <Field title={solo || draft.mode === "manual" ? "고객 안내문" : "AI 초안 · 수정 가능"}>
                <textarea value={draft.message} onChange={(event) => update({ message: event.target.value })} rows={6} required />
              </Field>
              <p>고객에게는 안내문만 표시됩니다. 작성 중인 내용은 이 탭에서 유지됩니다.</p>
            </Panel>
          </div>
          {error && <p className={css.error} role="alert">{error}</p>}
        </form>,
        <>
          {detailLink}
          <MoreActions label="작성 옵션">
            {solo ? link("compose", "복수 절차 요청") : <>
              {link(commonRequest?.stage === "waiting" ? "waiting" : "history", "보완 요청·답변 이력")}
              {link("leave-confirm", "초안 버리기")}
              <button className={styles.button} type="button" onClick={selectCompensation}>자율배상만 요청 · 기한 직접 지정</button>
            </>}
          </MoreActions>
          <button className={primaryAction} type="submit" form="supplement-draft">{draftTitle}</button>
        </>);
    case "send-confirm":
      return page("검토 및 확인", "보완 요청 발송 확인", "대상 절차, 보완할 자료, 제출 기한 및 고객 안내문을 확인합니다.",
        <ConfirmCard label="제출 기한" value={dueLabel(draft)} rows={[["대상 절차", targets(draft)], ["보완 자료", draft.material], ["고객 안내문", draft.message]]} />,
        <>{link("compose", "돌아가기")}{action(sendLabel, send)}</>, "발송하면 해당 절차만 보완 대기 상태로 전환됩니다.");
    case "waiting": {
      const waiting = request.stage === "waiting";
      return page(historyTrail, "보완 요청 #02 · 재제출 대기", "발송한 요청의 대상과 서버 제출 기한을 확인합니다.",
        columns("보완 요청 #02", [["대상 및 기한", `${targets(requestDraft)} · 제출 기한 ${dueLabel(requestDraft)}`], requestMaterial, ["고객 답변", waiting ? "재제출 대기" : "재제출 접수 완료"]],
          "절차별 상태", [
            ["환급", waiting ? `${evidenceName} 요청 미해결 · 심사 재개 대기` : request.stage === "resumed" ? "심사 진행 중" : "미해결 0건 · 심사 재개 가능"],
            ["자율배상", waiting && requestDraft.compensation ? `${evidenceName} 및 별도 신분증 요청 미해결 · 심사 재개 대기` : "별도 신분증 요청 미해결 · 심사 재개 대기"],
          ]), <>{detailLink}{waiting ? action("재제출 접수 예시", receive) : link("history", "재제출 검토", true)}</>);
    }
    case "history":
      return page("서류 보완 / 재제출 검토", "보완 요청·답변 이력", "고객 답변과 제출본을 비교하고 모든 요청이 해결된 절차만 심사를 재개합니다.",
        columns("요청 및 재제출 이력", [[`요청 #02 · ${targets(requestDraft, " 및 ")}`, `${requestDraft.material} · 제출 기한 ${dueLabel(requestDraft)}`], ["고객 답변", "거래일이 포함된 원본을 다시 제출했습니다."], ["첨부 및 버전 비교", "v1 최초 제출본 → v2 보완 제출본"]],
          "절차별 검토 결과", [
            ["환급", request.stage === "resumed" ? "요청 #02 해결 · 심사 진행 중" : "요청 #02 해결 · 미해결 0건"],
            ["자율배상", requestDraft.compensation ? "요청 #02 해결 · 별도 신분증 요청 1건 미해결" : "별도 신분증 요청 1건 미해결"],
            ["재개 대상", request.stage === "resumed" ? "환급 절차 재개 완료" : "환급 절차만 재개"],
          ]),
        <>{link("compose", "추가 보완 요청")}<TextLink href={caseReviewHref(incidentId, "supplements")}>사건 처리 이력</TextLink>
          {existing?.stage === "waiting" ? link("waiting", "재제출 대기 확인", true) :
          request.stage !== "resumed" && link("refund-resume", "환급 심사 재개 확인", true)}</>);
    case "refund-resume":
      return page("검토 및 확인", "환급 심사 재개 확인", "환급의 미해결 보완 요청이 0건이라 심사를 다시 시작합니다.",
        <ConfirmCard label="재개할 절차" value="환급" rows={[["다른 절차", "자율배상 · 신분증 보완 대기 유지"]]} tight />,
        <>{link("history", "돌아가기")}
          {existing?.stage === "waiting" ? link("waiting", "재제출 대기 확인", true) :
            <Link className={primaryAction} href={refundReviewHref(incidentId)} onNavigate={() => saveSupplementValue(incidentId, requestKey, { ...request, stage: "resumed" })}>환급 심사 재개</Link>}
        </>, "환급 절차만 심사를 재개합니다.");
    case "leave-confirm":
      return page("서류 보완 / 미저장 변경", "보완 요청 작성 중 이동 확인", "작성한 보완 안내문이 저장되지 않았습니다.",
        columns("작성 중인 내용", [["대상 자료", draft.material], ["이동 시", "작성한 안내문을 저장하지 않고 사건 상세로 이동합니다."]],
          "작성 계속", [["이 화면에서 돌아가면", "작성하던 요청을 이어서 편집합니다."]]),
        <><Link className={styles.button} href={detailHref} onClick={() => saveSupplementValue(incidentId, draftKey)}>변경 사항을 버리고 이동</Link>{link("compose", "작성 계속", true)}</>);
    case "compensation-send-confirm":
      return page("서류 보완 / 발송 미리보기", "자율배상 보완 요청 발송 확인", "고객에게 표시될 내용을 확인합니다.",
        columns("고객 안내문", [["보완 요청 자료", draft.material], ["안내문", draft.message], ["제출 기한", dueLabel(draft)]],
          "내부 업무 상태", [["대상 절차", "자율배상"], ["발송 후", "자율배상 보완 대기 · 환급 기존 상태 유지"]]),
        <>{link("compensation-compose", "작성 화면 돌아가기")}{action(sendLabel, send)}</>);
    case "compensation-sent":
      return page("서류 보완 / 발송 결과", "자율배상 보완 요청 발송 완료", "대상 절차와 발송한 안내문을 확인합니다.",
        columns("발송 내역", [["대상", "보완 요청 #03 · 자율배상"], ["자료", requestDraft.material], ["제출 기한", dueLabel(requestDraft)]],
          "절차별 상태", [["자율배상", "보완 대기 · 고객 재제출 대기"], ["환급", "기존 심사 상태 유지"]]),
        <>{detailLink}{link("compensation-waiting", "보완 요청 이력", true)}</>);
    case "compensation-waiting": {
      const waiting = request.stage === "waiting";
      return page(historyTrail, "보완 요청 #03 · 자율배상 재제출 대기", "발송한 요청의 대상과 제출 기한을 확인합니다.",
        columns("보완 요청 #03", [soloTargetAndDue, requestMaterial, ["고객 답변", waiting ? "재제출 대기" : "재제출 접수 완료"]],
          "절차별 상태", [["자율배상", waiting ? "미해결 1건 · 심사 재개 대기" : request.stage === "resumed" ? "심사 진행 중" : "검토 완료 · 미해결 요청 0건"], ["환급", "기존 상태 유지 · 이번 요청 대상에서 제외"]]),
        <>{link("compensation-sent", "발송 결과")}{waiting ? action("재제출 접수 예시", receive) : link("compensation-review", "재제출 검토", true)}</>);
    }
    case "compensation-review":
      return page(historyTrail, "보완 요청 #03 · 자율배상 재제출 검토", "같은 요청에 접수된 자료와 고객 답변을 확인합니다.",
        columns("보완 요청 #03", [soloTargetAndDue, ["고객 답변", `거래일이 표시된 ${requestDraft.material}을 첨부했습니다.`], ["검토 자료", `${requestDraft.material} v2 · 거래일 확인`]],
          "절차별 상태", [["자율배상", "검토 완료 · 미해결 요청 0건"], keepRefund]),
        <>{link("compensation-waiting", "이력 돌아가기")}{link(existing?.stage === "waiting" ? "compensation-waiting" : "compensation-resume",
          existing?.stage === "waiting" ? "재제출 대기 확인" : "자율배상 심사 재개 확인", true)}</>);
    case "compensation-resume":
      return page("서류 보완 / 심사 재개", "보완 요청 #03 · 자율배상 재개 확인", "자율배상의 미해결 보완 요청이 모두 해소됐습니다.",
        columns("재개 조건", [["보완 요청 #03", `${soloScope} · 해결`], ["남은 요청", "자율배상 0건"]],
          "절차별 반영", [["재개 대상", "자율배상"], keepRefund]),
        <>{link("compensation-review", "재제출 검토")}
          {existing?.stage === "waiting" ? link("compensation-waiting", "재제출 대기 확인", true) : action("자율배상 심사 재개", () => {
            saveSupplementValue(incidentId, requestKey, { ...request, stage: "resumed" });
            router.push(href("compensation-resumed"));
          })}
        </>);
    case "compensation-resumed":
      return page("서류 보완 / 처리 결과", "자율배상 심사 재개 완료", "보완 요청 #03의 검토 결과를 기록했습니다.",
        columns("보완 요청 #03", [soloTargetAndDue, ["처리 결과", "해결 · 자율배상 심사 재개"]],
          "절차별 상태", [["자율배상", "심사 진행 중"], keepRefund]),
        <Link className={primaryAction} href={detailHref}>사건 상세</Link>);
  }
}
