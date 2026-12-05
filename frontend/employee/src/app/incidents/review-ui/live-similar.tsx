"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { analysisHref } from "../../analysis-routes";
import {
  EmployeeApiError, employeeRequest, errorState, getAiJob, getSimilarCases, requestSimilarExplanation,
  type SimilarCase, type SimilarCases, type SimilarTag,
} from "../../employee-service";
import styles from "../../page.module.css";
import { ActionLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { CheckedText } from "./checked-text";
import { jobLabels } from "./live-analysis";
import { Tag } from "./review-shared";
import css from "./live-similar.module.css";

const pollMs = 3000;
const isActive = (status: string) => status === "QUEUED" || status === "RUNNING";
const won = (amount: number) => `${amount.toLocaleString("ko-KR")}원`;
const rejectLabels = { EXCLUDED: "제외 사유", GROSS_NEGLIGENCE: "중과실" } as const;

// 과거 사건의 배상비율은 가정 규칙으로 만든 값이라 추천 비율이 아니라 참고 사례의 결정으로 보여 준다.
function DecisionTag({ decision }: { decision: SimilarCase["decision"] }) {
  return decision.kind === "APPROVED"
    ? <Tag tone="green">승인 {decision.rate}%</Tag>
    : <Tag tone="red">반려{decision.rejectKind && `(${rejectLabels[decision.rejectKind]})`}</Tag>;
}

function TagNames({ tags, empty }: { tags: SimilarTag[]; empty: string }) {
  return tags.length ? <ul className={css.codes}>{tags.map((tag) => <li key={tag.code}>{tag.name}</li>)}</ul> : <>{empty}</>;
}

export function LiveSimilarCases({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const [data, setData] = useState<SimilarCases>();
  const [revision, setRevision] = useState(0);
  const [selection, setSelection] = useState<number>();
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");

  const reload = () => setRevision((value) => value + 1);
  const toStatusScreen = (problem: unknown) => {
    const state = errorState(problem);
    if (state !== "error") router.replace(`/incidents/status?state=${state}`);
    return state === "error";
  };

  useEffect(() => {
    const controller = new AbortController();
    getSimilarCases(incidentId, controller.signal).then(setData).catch((problem: unknown) => {
      if (controller.signal.aborted) return;
      if (toStatusScreen(problem)) setMessage("유사사례를 불러오지 못했습니다.");
    });
    return () => controller.abort();
    // toStatusScreen은 router만 쓰는 함수라 revision과 incidentId만 기준으로 한다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [incidentId, revision]);

  // 진행 중인 설명 작업이 끝날 때까지 3초마다 상태(EMP-07)를 보고, 끝나면 목록과 결과를 다시 읽는다.
  const activeJobId = data?.explanation && isActive(data.explanation.status) ? data.explanation.jobId : undefined;
  useEffect(() => {
    if (activeJobId === undefined) return;
    const controller = new AbortController();
    let timer: ReturnType<typeof setTimeout>;
    const poll = () => {
      getAiJob(activeJobId, controller.signal).then((status) => {
        if (isActive(status.jobStatus)) timer = setTimeout(poll, pollMs);
        else setRevision((value) => value + 1);
      }).catch((problem: unknown) => {
        if (controller.signal.aborted) return;
        if (toStatusScreen(problem)) setMessage("작업 상태를 확인하지 못했습니다. 화면을 새로 열어 주세요.");
      });
    };
    timer = setTimeout(poll, pollMs);
    return () => {
      controller.abort();
      clearTimeout(timer);
    };
    // 같은 작업을 다시 조회하지 않게 작업 번호만 기준으로 한다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeJobId]);

  async function run(action: () => Promise<unknown>, fallback: string, conflict: string) {
    if (busy) return;
    setBusy(true);
    setMessage("");
    try {
      await action();
    } catch (problem) {
      if (problem instanceof EmployeeApiError && problem.status === 409) setMessage(conflict);
      else if (toStatusScreen(problem)) setMessage(fallback);
    } finally {
      setBusy(false);
      reload();
    }
  }

  const header = <WorkspaceTitle trail="AI 검토" title="유사사례 검색·비교">
    <ActionLink href={analysisHref(incidentId, "approval")}>‹ 이전 화면으로</ActionLink>
  </WorkspaceTitle>;

  if (!data) return <main className={`${styles.main} ${work.compactPage}`}>
    {header}
    {message ? <p role="alert">{message}</p> : <p role="status">유사사례를 불러오는 중입니다.</p>}
  </main>;

  if (data.status === "NO_TAGGING" || !data.current) return <main className={`${styles.main} ${work.compactPage}`}>
    {header}
    <p role="status">현재 사건의 자율배상 태깅 결과가 아직 없어 유사사례를 찾을 수 없습니다. 태깅이 끝난 뒤 다시 열어 주세요.</p>
  </main>;

  const { current, cases, explanation, explainBlockedReason } = data;
  const selected = cases.find((item) => item.incidentId === selection) ?? cases[0];
  // 설명 결과는 사례 번호 순서로 저장돼 있어, 입력에 든 사건 번호로 지금 선택한 사례의 설명을 찾는다.
  const detail = explanation?.result?.data;
  const caseNo = detail && selected ? detail.inputs.cases.findIndex((item) => item.incidentId === selected.incidentId) + 1 : 0;
  const explained = caseNo ? detail?.cases.find((item) => item.caseNo === caseNo) : undefined;
  const active = explanation !== null && isActive(explanation.status);

  return <main className={`${styles.main} ${work.compactPage}`}>
    {header}
    {message && <p role="status">{message}</p>}
    <section className={css.notice}>
      <p>유사사례는 참고용입니다. 심사 판단은 현재 사건의 원본 증빙을 기준으로 하세요.</p>
      <p>표시된 승인 비율과 반려는 추천이 아니라 참고 사례에서 내려진 결정입니다. 유사도 점수는 정해진 규칙으로 계산한 값입니다.</p>
    </section>
    <section className={css.current} aria-label="현재 사건">
      <strong>현재 사건 · {current.incidentNumber}</strong>
      <dl>
        <div><dt>태그</dt><dd><TagNames tags={current.tags} empty="해당 행위 없음" /></dd></div>
        <div><dt>피해액</dt><dd>{won(current.damageAmount)}</dd></div>
        <div><dt>이체 건수</dt><dd>{current.transactionCount}건</dd></div>
      </dl>
    </section>

    {!selected ? <p role="status">비교할 자율배상 결정 사례가 없습니다.</p> : <div className={css.layout}>
      <section className={css.panel}>
        <h2>유사사례 목록</h2>
        <p>{cases.length}건 · 점수 높은 순</p>
        <div className={css.list}>
          {cases.map((item) => <button type="button" className={css.option} key={item.incidentId}
            aria-pressed={selected.incidentId === item.incidentId} onClick={() => setSelection(item.incidentId)}>
            <span className={css.optionHead}><b>{item.incidentNumber}</b><span className={css.score}>{item.score}점</span></span>
            <span><small>참고 사례의 결정</small> <DecisionTag decision={item.decision} /></span>
          </button>)}
        </div>
      </section>

      <section className={css.panel}>
        <h2>{selected.incidentNumber}</h2>
        <p>유사도 {selected.score}점 · 참고 사례의 결정 <DecisionTag decision={selected.decision} /></p>
        <table className={css.compare}>
          <thead><tr><th scope="col">항목</th><th scope="col">현재 사건</th><th scope="col">선택 사례</th></tr></thead>
          <tbody>
            <tr>
              <th scope="row">태그<small>{selected.tag.score} / 70점</small></th>
              <td><TagNames tags={[...selected.tag.common, ...selected.tag.onlyCurrent]} empty="없음" />
                {selected.tag.onlyCurrent.length > 0 && <small>이 사례에는 없는 태그 {selected.tag.onlyCurrent.length}개 포함</small>}</td>
              <td><TagNames tags={[...selected.tag.common, ...selected.tag.onlyOther]} empty="없음" />
                {selected.tag.onlyOther.length > 0 && <small>현재 사건에는 없는 태그 {selected.tag.onlyOther.length}개 포함</small>}</td>
            </tr>
            <tr>
              <th scope="row">피해액<small>{selected.damage.score} / 15점</small></th>
              <td>{won(selected.damage.current)}</td><td>{won(selected.damage.other)}</td>
            </tr>
            <tr>
              <th scope="row">이체 건수<small>{selected.count.score} / 15점</small></th>
              <td>{selected.count.current}건</td><td>{selected.count.other}건</td>
            </tr>
          </tbody>
        </table>

        <h3>AI 공통점·차이점</h3>
        {explanation === null && <p>AI 비교 설명은 요청하면 상위 3건에 대해 만들어집니다.</p>}
        {explanation?.outdated && !active && <p className={css.status} role="status">
          상위 사례나 분석 결과가 바뀌어 지금 설명은 지난 입력으로 만든 것입니다. 다시 만들어 주세요.</p>}
        {active && <p className={css.status} role="status">AI 비교 설명 {jobLabels[explanation.status]} · 끝나면 자동으로 보여 드립니다.</p>}
        {explanation?.status === "FAILED" && <p className={css.status} role="alert">
          AI 비교 설명을 만들지 못했습니다.{explanation.failureReason && ` ${explanation.failureReason}`}</p>}
        {explanation?.status === "DONE" && !explained && <p>{caseNo
          ? "이 사례의 설명이 없습니다."
          : "이 사례는 지금 설명에 들어 있지 않습니다. 상위 3건만 설명을 만듭니다."}</p>}
        {explained && <>
          <h4>공통점</h4>
          {explained.commonPoints.length ? <ul className={css.points}>
            {explained.commonPoints.map((point, index) => <li key={index}><CheckedText text={point.displayText} check={point} /></li>)}
          </ul> : <p>AI가 찾은 공통점이 없습니다.</p>}
          <h4>차이점</h4>
          {explained.differences.length ? <ul className={css.points}>
            {explained.differences.map((point, index) => <li key={index}><CheckedText text={point.displayText} check={point} /></li>)}
          </ul> : <p>AI가 찾은 차이점이 없습니다.</p>}
        </>}
        {explainBlockedReason && <p className={css.status}>{explainBlockedReason}</p>}
        <div className={css.actions}>
          {(explanation === null || explanation.outdated) && <button className={styles.primary} type="button"
            disabled={busy || active || explainBlockedReason !== null}
            onClick={() => void run(() => requestSimilarExplanation(incidentId), "AI 비교 설명 요청을 처리하지 못했습니다.", "지금은 AI 비교 설명을 만들 수 없습니다.")}>
            {explanation === null ? "AI 비교 설명 만들기" : "AI 비교 설명 다시 만들기"}</button>}
          {explanation?.status === "FAILED" && !explanation.outdated && <button className={styles.button} type="button" disabled={busy}
            onClick={() => void run(() => employeeRequest(`employee/jobs/${explanation.jobId}/retry`, { method: "POST" }),
              "다시 요청을 처리하지 못했습니다.", "다시 돌릴 수 없는 작업입니다.")}>다시 시도</button>}
        </div>
      </section>
    </div>}
  </main>;
}
