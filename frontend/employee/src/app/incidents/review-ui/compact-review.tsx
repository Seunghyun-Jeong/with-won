"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type FormEvent, type ReactNode } from "react";
import { analysisHref, analysisScreens, type AnalysisScreen, type CompactScreen } from "../../analysis-routes";
import styles from "../../page.module.css";
import { ActionLink, CaseBanner, InfoCard, MoreActions, TextLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import css from "./review.module.css";
import { saveReviewValue, useReviewDraft, useReviewValue } from "./review-session";

type Row = readonly [label: string, value: ReactNode];
type Panel = readonly [heading: string, rows: readonly Row[]];

function Cards({ panels }: { panels: readonly Panel[] }) {
  return <div className={work.columns}>
    {panels.map(([heading, rows]) => (
      <section key={heading} className={work.panel}>
        <h2>{heading}</h2>
        {rows.map(([label, value]) => typeof value === "string"
          ? <InfoCard key={label} label={label} description={value} />
          : <div key={label} className={work.infoCard}><strong>{label}</strong><div>{value}</div></div>)}
      </section>
    ))}
  </div>;
}

function Field({ incidentId, screen, name, label, value }: {
  incidentId: string; screen: string; name: string; label: string; value: string;
}) {
  const [draft, setDraft] = useReviewDraft(incidentId, `compact.${screen}.${name}`);
  const props = { className: css.cardInput, name, "aria-label": label, value: draft ? JSON.parse(draft) as string : value, required: true };
  return name === "reason"
    ? <textarea {...props} rows={4} onChange={(event) => setDraft(JSON.stringify(event.target.value))} />
    : <input {...props} onChange={(event) => setDraft(JSON.stringify(event.target.value))} />;
}

const defaultAddition = "11.23 11:52 · 추가 이체 확인";
const defaultEdit = "11.23 11:31 · 피해 이체";
const editReason = "이체확인증에 기록된 시각으로 수정합니다.";

export function CompactReview({ incidentId, screen }: { incidentId: string; screen: CompactScreen }) {
  const router = useRouter();
  const href = (next: AnalysisScreen) => analysisHref(incidentId, next);
  const detail = `/incidents/${encodeURIComponent(incidentId)}`;
  const added = useReviewValue(incidentId, "added");
  const removed = useReviewValue(incidentId, "removed");
  const edited = useReviewValue(incidentId, "edited");
  const decided = useReviewValue(incidentId, "decision");
  const amended = useReviewValue(incidentId, "classification");
  const [addedItem, addedEvidence, ...addedReason] = added ? added.split("\n") : [defaultAddition, "은행 거래기록 TR-003"];
  const [editedItem, ...editedReasonLines] = edited ? edited.split("\n") : [defaultEdit, editReason];
  const editedReason = editedReasonLines.join("\n");
  const title = analysisScreens[screen].title;
  const classificationReason = useReviewValue(incidentId, "classification.reason");
  const [feedback, setFeedback] = useState("");
  const field = (name: string, label: string, value: string) =>
    <Field key={name} incidentId={incidentId} screen={screen} name={name} label={label} value={value} />;

  function go(next: AnalysisScreen, field?: string, names?: string[]) {
    return (event: FormEvent<HTMLFormElement>) => {
      event.preventDefault();
      if (field && names) {
        const data = new FormData(event.currentTarget);
        saveReviewValue(incidentId, field, names.map((name) => String(data.get(name) ?? "").trim()).join("\n"));
        names.forEach((name) => saveReviewValue(incidentId, `compact.${screen}.${name}`, ""));
      }
      router.push(href(next));
    };
  }

  function saveClassification(value: string) {
    return (event: FormEvent<HTMLFormElement>) => {
      event.preventDefault();
      saveReviewValue(incidentId, "classification", value);
      router.push(detail);
    };
  }

  let trail = "AI 검토 / 타임라인";
  let description: string;
  let panels: Panel[] = [];
  let confirmation: ReactNode;
  let actions: ReactNode;
  let sideActions: ReactNode;
  let submit: ((event: FormEvent<HTMLFormElement>) => void) | undefined;

  switch (screen) {
    case "security":
      trail = "AI 검토 / 은행 보안 기록";
      description = "접속·기기·이상거래 탐지와 고객 응답을 시각별로 확인합니다.";
      panels = [
        ["접속 및 기기", [["09:03 · 접속 로그", "모바일 앱 · 세션 SE-0125"], ["09:04 · 기기 정보", "신규 기기 · 식별자 마스킹"], ["09:12 · FDS 탐지", "신규 기기 및 이체 패턴 변화"]]],
        ["추가 인증 및 경고", [["09:13 · 추가 인증", "인증 결과 미확인"], ["09:14 · 위험 경고", "고객에게 거래 위험 경고 표시"], ["09:14 · 고객 응답", "경고 확인 · 이체 계속 선택"]]],
      ];
      actions = <><ActionLink href={detail}>사건 상세</ActionLink><ActionLink href={href("approval")} primary>AI 근거 확인</ActionLink></>;
      break;
    case "history":
      trail = "AI 검토 / 분석 버전";
      description = "AI 원본, 이전 확정값과 변경 제안을 비교하고 담당자 처리 결과를 확인합니다.";
      panels = [
        ["분석 값 비교", [["AI 원본 R-003", "TR-002 송금 시각 11:46"], ["이전 확정값", "TR-002 송금 시각 11:47 · 은행 거래기록"], ["변경 제안 R-004", "TR-002 송금 시각 11:47 · 근거 추가"]]],
        ["처리 이력", [[decided || "변경안 검토 중", "송금 시각 변경안 승인 · 은행 거래기록 첨부"], ["무시", "피싱 연락 시각 변경안 무시 · 원본 근거 부족"]]],
      ];
      actions = <ActionLink href={href("reanalysis")} primary>AI 재분석</ActionLink>;
      break;
    case "classification":
      trail = "AI 검토 / 증빙자료";
      description = "AI가 분류한 문서 유형을 원본과 대조하고 담당자가 수정합니다.";
      panels = [
        ["증빙 원본 정보", [["문서", "재제출 증빙 v2"], ["AI 분류", "대화 캡처"], ["확인 근거", "거래 시각, 금액, 수취 계좌가 포함된 이체확인증"]]],
        ["문서 유형 수정", [["변경할 유형", <select key="classification" name="classification" defaultValue={amended || "이체확인증"}>
          <option>이체확인증</option><option>기타 증빙</option>
        </select>], ["변경 사유", field("reason", "변경 사유", classificationReason || "원본에 표시된 거래 항목 확인")],
        ["저장된 분류", amended || "아직 저장한 변경이 없습니다."]]],
      ];
      submit = (event) => {
        event.preventDefault();
        const data = new FormData(event.currentTarget);
        saveReviewValue(incidentId, "classification", String(data.get("classification")));
        saveReviewValue(incidentId, "classification.reason", String(data.get("reason")).trim());
        saveReviewValue(incidentId, "compact.classification.reason", "");
        setFeedback("분류 변경을 저장했습니다.");
      };
      actions = <><TextLink href={detail}>사건 상세</TextLink><button className={styles.primary}>분류 변경 저장</button></>;
      sideActions = <MoreActions label="분류 화면 옵션"><TextLink href={href("classification-type")}>기타 증빙 분류 화면</TextLink>
        <TextLink href={href("classification-confirm")}>이체확인증 분류 확인 화면</TextLink></MoreActions>;
      break;
    case "classification-type":
      trail = "AI 검토 / 증빙자료";
      description = "원본과 대조한 뒤 담당자가 문서 유형을 변경합니다.";
      panels = [
        ["증빙 정보", [["AI 원본 분류", "대화 캡처"], ["직원 선택", "기타 증빙"], ["변경 사유", "원본만으로 거래 정보를 확인할 수 없습니다."]]],
        ["변경 이력", [["이전 값", "대화 캡처"], ["새 값", "기타 증빙"]]],
      ];
      submit = saveClassification("기타 증빙");
      actions = <><ActionLink href={href("classification")}>분류 화면 돌아가기</ActionLink><button className={styles.primary}>분류 변경 저장</button></>;
      break;
    case "classification-confirm":
      trail = "검토 및 확인";
      description = "증빙자료 분류를 이체확인증으로 변경합니다.";
      confirmation = <><section className={css.confirmValue}><p>변경할 분류</p><h2>이체확인증</h2></section><p className={css.confirmNote}>기존 AI 분류와 담당자 수정 결과를 이력에 보관합니다.</p></>;
      submit = saveClassification("이체확인증");
      actions = <><ActionLink href={href("classification")}>돌아가기</ActionLink><button className={styles.primary}>분류 변경 저장</button></>;
      break;
    case "timeline":
      description = "근거를 확인하고 사건을 추가·수정·제외한 뒤 변경 사유를 기록합니다.";
      panels = [
        ["타임라인 항목", [
          ["11:28 · 피싱 연락", "대화 캡처 · 기존 항목"], [editedItem.replace(/^11\.23 /, ""), "이체확인증 · 수정 선택"],
          ...(!removed ? [["11:47 · 2차 피해 이체", "은행 거래기록 · 기존 항목"]] as const : []),
          ...(added ? [[addedItem.replace(/^11\.23 /, ""), addedEvidence]] as const : []),
        ]],
        ["항목 편집", [
          ["일시 및 사건 설명", field("event", "일시 및 사건 설명", editedItem)],
          ["근거", <Link key="evidence" className={css.inlineLink} href={href("transfer") + "?from=timeline"}>이체확인증 TR-001 · 원본 열기</Link>],
          ["변경 사유 · 필수", field("reason", "변경 사유", editedReason)],
        ]],
      ];
      submit = (event) => {
        if ((event.nativeEvent as SubmitEvent).submitter?.getAttribute("value") === "preview") {
          go("timeline-confirm", "timeline-draft", ["event", "reason"])(event);
          return;
        }
        event.preventDefault();
        const data = new FormData(event.currentTarget);
        saveReviewValue(incidentId, "edited", `${String(data.get("event")).trim()}\n${String(data.get("reason")).trim()}`);
        ["event", "reason"].forEach((name) => saveReviewValue(incidentId, `compact.timeline.${name}`, ""));
        setFeedback("타임라인 변경을 저장했습니다.");
      };
      actions = <><TextLink href={href("reanalysis")}>AI 재분석</TextLink><button className={styles.primary}>타임라인 저장</button></>;
      sideActions = <MoreActions label="타임라인 작업"><TextLink href={href("timeline-add")}>항목 추가</TextLink>
        <TextLink href={href("timeline-remove")}>항목 제외</TextLink><button type="submit" value="preview">저장 전 확인</button></MoreActions>;
      break;
    case "timeline-confirm":
      trail = "검토 및 확인";
      description = "변경 항목과 근거, 변경 사유를 확인합니다.";
      confirmation = <p className={css.confirmNote}>이전 확정값과 수정 이력을 보관합니다.</p>;
      submit = (event) => {
        event.preventDefault();
        const draft = sessionStorage.getItem(`withwon.employee.review.${incidentId}.timeline-draft`);
        saveReviewValue(incidentId, "edited", draft || `${defaultEdit}\n${editReason}`);
        router.push(href("reanalysis"));
      };
      actions = <><ActionLink href={href("timeline")}>돌아가기</ActionLink><button className={styles.primary}>타임라인 변경 저장</button></>;
      break;
    case "timeline-add":
      description = "사건 시각과 내용을 입력하고 근거를 연결합니다.";
      panels = [
        ["추가 항목", [
          ["일시 및 설명", field("event", "일시 및 설명", defaultAddition)],
          ["근거 · 필수", field("evidence", "근거", "은행 거래기록 TR-003")],
          ["추가 사유 · 필수", field("reason", "추가 사유", "새 거래 기록에서 추가 이체를 확인했습니다.")],
        ]],
        ["저장 예정", [["변경 유형", "신규 항목 추가"], ["변경 이력", "기존 타임라인을 보존하고 새 이력을 기록합니다."]]],
      ];
      submit = go("timeline-added", "added", ["event", "evidence", "reason"]);
      actions = <><ActionLink href={href("timeline")}>편집 화면 돌아가기</ActionLink><button className={styles.primary}>추가 내용 저장</button></>;
      break;
    case "timeline-added":
      trail = "AI 검토 / 저장 결과";
      description = "새 항목을 확정 타임라인에 추가했습니다.";
      panels = [["추가된 항목", [[addedItem, addedEvidence]]], ["변경 이력", [["추가 사유", addedReason.join("\n") || "기록된 사유가 없습니다."]]]];
      actions = <><ActionLink href={href("history")}>AI 분석 변경 이력</ActionLink><ActionLink href={href("reanalysis")} primary>AI 재분석</ActionLink></>;
      break;
    case "timeline-remove":
      description = "제외할 사건과 변경 사유를 확인합니다.";
      panels = [
        ["제외 항목", [
          ["일시 및 설명", "11.23 11:47 · 2차 피해 이체"], ["근거", "은행 거래기록 · 중복 대조 결과"],
          ["제외 사유 · 필수", field("reason", "제외 사유", "동일 거래가 타임라인에 중복으로 등록됐습니다.")],
        ]],
        ["저장 예정", [["표시 결과", "확정 타임라인에서 제외"], ["변경 이력", "기존 항목과 제외 사유를 보관합니다."]]],
      ];
      submit = go("timeline-removed", "removed", ["reason"]);
      actions = <><ActionLink href={href("timeline")}>편집 화면 돌아가기</ActionLink><button className={styles.primary}>제외 내용 저장</button></>;
      break;
    case "timeline-removed":
      trail = "AI 검토 / 저장 결과";
      description = "중복 항목을 확정 타임라인에서 제외했습니다.";
      panels = [["제외된 항목", [["11.23 11:47 · 2차 피해 이체", "은행 거래기록"]]], ["변경 이력", [["제외 사유", removed || "동일 거래 중복 등록"]]]];
      actions = <><ActionLink href={href("history")}>AI 분석 변경 이력</ActionLink><ActionLink href={href("reanalysis")} primary>AI 재분석</ActionLink></>;
      break;
  }

  const body = <>
    {confirmation ?? <Cards panels={panels} />}
    {feedback && <p role="status">{feedback}</p>}
    <div className={css.compactActions}>
      <div>{actions}</div>{sideActions && <div>{sideActions}</div>}
    </div>
  </>;

  return <main className={`${styles.main} ${work.compactPage} ${css.compact} ${confirmation ? css.confirmation : ""}`}>
    <WorkspaceTitle trail={trail} title={title} description={description} />
    <CaseBanner subtitle="김○○ · 담당 직원 검토" />
    {submit ? <form onSubmit={submit}>{body}</form> : body}
  </main>;
}
