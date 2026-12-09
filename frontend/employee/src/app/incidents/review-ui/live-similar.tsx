"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { caseSectionHref } from "../[incidentId]/workspace/case-sections";
import { similarRateAnchor } from "../[incidentId]/workspace/similar-rate-panel";
import {
  EmployeeApiError, employeeRequest, errorState, getAiJob, getSimilarCases, requestSimilarExplanation, similarMinScore,
  type SimilarCases, type SimilarDecision, type SimilarFraud, type SimilarTag,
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

// 과거 사건의 배상비율은 가정 규칙으로 만든 값이라 추천 비율이 아니라 참고 사례의 확정된 결정으로만 보여 준다.
// 결정 종류(지급/반려)만 색 태그로 두고 비율·금액·사유는 일반 글자로 붙인다. 태그가 길어지면 표 칸을 넘치고 눈에 띄는 부분이 흐려진다.
function DecisionTag({ decision }: { decision: SimilarDecision }) {
  return decision.kind === "APPROVED"
    // 비율과 배상금은 줄을 나눠 각각 통째로 둔다. 한 줄로 이으면 칸이 좁을 때 "배상금 6,912,"처럼 중간에서 잘린다.
    ? <span className={css.decision}><Tag tone="green">지급</Tag>
      <span className={css.decisionText}>
        <span>확정 배상 비율 {decision.rate}%</span>
        {decision.amount !== null && <span>배상금 {won(decision.amount)}</span>}
      </span></span>
    : <span className={css.decision}><Tag tone="red">반려</Tag>
      {decision.rejectKind && <span className={css.decisionText}><span>{rejectLabels[decision.rejectKind]}</span></span>}</span>;
}

function TagNames({ tags, empty }: { tags: SimilarTag[]; empty: string }) {
  return tags.length ? <ul className={css.codes}>{tags.map((tag) => <li key={tag.code}>{tag.name}</li>)}</ul> : <>{empty}</>;
}

const fraudName = (fraud: SimilarFraud) => fraud?.name ?? "모름";

export function LiveSimilarCases({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const [data, setData] = useState<SimilarCases>();
  const [revision, setRevision] = useState(0);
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
    {/* 이 화면은 자율배상 심사의 유사 사례 참고 배상비율 칸에서 들어오므로 그 칸 위치로 돌아간다. */}
    <ActionLink href={`${caseSectionHref(incidentId, "compensation")}#${similarRateAnchor}`}>‹ 자율배상 심사로</ActionLink>
  </WorkspaceTitle>;

  if (!data) return <main className={`${styles.main} ${work.compactPage}`}>
    {header}
    {message ? <p role="alert">{message}</p> : <p role="status">유사사례를 불러오는 중입니다.</p>}
  </main>;

  if (data.status === "NO_TAGGING" || !data.current) return <main className={`${styles.main} ${work.compactPage}`}>
    {header}
    <p role="status">현재 사건의 자율배상 태깅 결과가 아직 없어 유사사례를 찾을 수 없습니다. 태깅이 끝난 뒤 다시 열어 주세요.</p>
  </main>;

  const { current, cases, explanation, explainBlockedReason, usesSuggestion } = data;
  // 화면에는 유사도 기준 이상만 보인다. AI 고르기 요청 가능 여부와 안내 문구의 후보 수는 서버가 준 전체 후보(cases) 기준이다.
  const shownCases = cases.filter((item) => item.score >= similarMinScore);
  const scoreOf = (caseNo: number) => cases.find((item) => item.caseNo === caseNo)?.score;
  const picks = explanation?.result?.picks.filter((pick) => (scoreOf(pick.caseNo) ?? 0) >= similarMinScore);
  const active = explanation !== null && isActive(explanation.status);

  return <main className={`${styles.main} ${work.compactPage}`}>
    {header}
    {message && <p role="status">{message}</p>}
    {/* 안내는 한 문장씩 한 줄로 나눠 목록으로 둔다. 긴 두 문장을 한 줄에 이으면 줄 끝에서 어절이 애매하게 잘린다. */}
    <section className={css.notice}>
      <strong>참고용이며 결정은 담당자가 합니다. 심사 판단은 현재 사건의 원본 증빙을 기준으로 하세요.</strong>
      <ul>
        <li>표시된 지급 비율과 반려는 추천이 아니라 참고 사례에서 이미 내려진 결정입니다.</li>
        <li>후보는 정해진 규칙의 점수로 추렸고, 어느 사례가 비슷한지는 AI가 후보 안에서 흐름을 보고 골랐습니다.</li>
        <li>유사도 {similarMinScore}점 이상인 사례만 보여 줍니다.</li>
        {usesSuggestion && <li>점검 결과 확정 전이라 제안값으로 추렸습니다.</li>}
      </ul>
    </section>
    <section className={css.current} aria-label="현재 사건">
      <strong>현재 사건 · {current.incidentNumber}</strong>
      <dl>
        <div><dt>수법</dt><dd>{fraudName(current.fraudType)}</dd></div>
        <div><dt>태그</dt><dd><TagNames tags={current.tags} empty="해당 행위 없음" /></dd></div>
        <div><dt>해당 항목</dt><dd><TagNames tags={current.items} empty="없음" /></dd></div>
        <div><dt>피해액</dt><dd>{won(current.damageAmount)}</dd></div>
      </dl>
    </section>

    {cases.length === 0 ? <p role="status">비교할 자율배상 결정 사례가 없습니다.</p> : <>
      <section className={css.panel}>
        <h2>AI가 고른 비슷한 사례</h2>
        {explanation === null && <p>AI가 후보 {cases.length}건 중 흐름과 과실이 비슷한 3~5건을 고르고 이유와 현재 사건과 다른 점을 씁니다.</p>}
        {explanation?.outdated && !active && <p className={css.status} role="status">
          후보나 분석 결과, 점검 결과가 바뀌어 지금 내용은 지난 입력으로 만든 것입니다. 다시 만들어 주세요.</p>}
        {active && <p className={css.status} role="status">AI 사례 고르기 {jobLabels[explanation.status]} · 끝나면 자동으로 보여 드립니다.</p>}
        {explanation?.status === "FAILED" && <p className={css.status} role="alert">
          AI 사례 고르기를 만들지 못했습니다.{explanation.failureReason && ` ${explanation.failureReason}`}</p>}
        {picks && picks.length === 0 && <p className={css.status}>AI가 고른 사례 중 유사도 {similarMinScore}점 이상인 사례가 없습니다.</p>}
        {picks && picks.length > 0 && <ul className={css.cards}>
          {picks.map((pick) => <li key={pick.caseNo} className={css.card}>
            <div className={css.cardHead}>
              <b>{pick.incidentNumber}</b>
              {pick.contrast && <Tag tone="amber">결정이 갈린 사례</Tag>}
              <DecisionTag decision={pick.decision} />
            </div>
            <h3>고른 이유</h3>
            <p><CheckedText text={pick.reason.displayText} check={pick.reason} /></p>
            <h3>현재 사건과 다른 점</h3>
            {pick.differences.length ? <ul className={css.points}>
              {pick.differences.map((point, index) => <li key={index}><CheckedText text={point.displayText} check={point} /></li>)}
            </ul> : <p>AI가 찾은 차이점이 없습니다.</p>}
          </li>)}
        </ul>}
        {explainBlockedReason && <p className={css.status}>{explainBlockedReason}</p>}
        <div className={css.actions}>
          {(explanation === null || explanation.outdated) && <button className={styles.primary} type="button"
            disabled={busy || active || explainBlockedReason !== null}
            onClick={() => void run(() => requestSimilarExplanation(incidentId), "AI 사례 고르기 요청을 처리하지 못했습니다.", "지금은 AI 사례 고르기를 만들 수 없습니다.")}>
            {explanation === null ? "AI 비슷한 사례 고르기" : "AI 비슷한 사례 다시 고르기"}</button>}
          {explanation?.status === "FAILED" && !explanation.outdated && <button className={styles.button} type="button" disabled={busy}
            onClick={() => void run(() => employeeRequest(`employee/jobs/${explanation.jobId}/retry`, { method: "POST" }),
              "다시 요청을 처리하지 못했습니다.", "다시 돌릴 수 없는 작업입니다.")}>다시 시도</button>}
        </div>
      </section>

      <details className={css.candidates}>
        <summary>후보 {shownCases.length}건 목록 (유사도 {similarMinScore}점 이상, 점수 높은 순)</summary>
        <table className={css.compare}>
          {/* 결정 태그가 가장 길어 결정 칸을 넓히고 번호 칸을 줄인다. 칸 너비가 같으면 태그가 점수 칸까지 넘친다. */}
          <colgroup>
            <col style={{ width: "6%" }} /><col style={{ width: "12%" }} /><col style={{ width: "26%" }} /><col style={{ width: "8%" }} />
            <col /><col /><col /><col />
          </colgroup>
          <thead><tr>
            <th scope="col">번호</th><th scope="col">사건</th><th scope="col">결정</th><th scope="col">점수</th>
            <th scope="col">판정 / 40</th><th scope="col">태그 / 30</th><th scope="col">수법 / 20</th><th scope="col">피해액 / 10</th>
          </tr></thead>
          <tbody>
            {shownCases.length === 0 && <tr><td colSpan={8}>유사도 {similarMinScore}점 이상인 후보가 없습니다.</td></tr>}
            {shownCases.map((item) => <tr key={item.incidentId}>
              <td>{item.caseNo}</td>
              <th scope="row">{item.incidentNumber}</th>
              <td><DecisionTag decision={item.decision} /></td>
              <td>{item.score}점</td>
              <td>{item.items.score}<small>공통 {item.items.common.length}개</small></td>
              <td>{item.tag.score}<small>공통 {item.tag.common.length}개</small></td>
              <td>{item.fraud.score}<small>{fraudName(item.fraud.other)}</small></td>
              <td>{item.damage.score}<small>{won(item.damage.other)}</small></td>
            </tr>)}
          </tbody>
        </table>
      </details>
    </>}
  </main>;
}
