"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { analysisHref } from "../../../analysis-routes";
import { errorState, getEmployeeIncident, getSimilarCases, similarMinScore, type SimilarCases, type SimilarDecision } from "../../../employee-service";
import { AccessRequestDialog } from "../../dashboard/access-request-dialog";
import { Badge } from "./workspace-shared";
import css from "./case-workspace.module.css";
import styles from "./similar-rate-panel.module.css";

const won = (amount: number) => `${amount.toLocaleString("ko-KR")}원`;
// 유사사례 화면의 "자율배상 심사로"가 이 칸으로 돌아오게 하는 앵커
export const similarRateAnchor = "similar-rate";
const rejectLabels = { EXCLUDED: "제외 사유", GROSS_NEGLIGENCE: "중과실" } as const;
// AI가 고른 사례가 없을 때 유사도 순으로 보여 줄 개수
const fallbackCount = 5;
// 유사도가 기준(similarMinScore) 이상인 사례만 참고로 보인다. AI가 대조용으로 고른 사례도 같은 기준을 적용한다.
const minScore = similarMinScore;

type Row = { key: string; incidentId: number; incidentNumber: string; score?: number; decision: SimilarDecision; reason?: string; contrast: boolean };

// AI가 고른 사례(이유 포함)가 있으면 그것을, 없으면 유사도 상위 후보를 결정 값만으로 보여 준다.
// 화면에서 AI 고르기를 새로 요청하지 않는다. 시연 중 기다림을 만들지 않고, 요청은 유사 사례 화면에서 한다.
function rowsOf(data: SimilarCases): { rows: Row[]; picked: boolean } {
  const scoreOf = (caseNo: number) => data.cases.find((item) => item.caseNo === caseNo)?.score;
  const picks = data.explanation?.result?.picks ?? [];
  if (picks.length > 0) {
    // 점수를 모르는 사례(후보 목록에 없는 고르기 결과)는 기준을 확인할 수 없어 뺀다.
    return { picked: true, rows: picks.map((pick) => ({
      key: `p${pick.caseNo}`, incidentId: pick.incidentId, incidentNumber: pick.incidentNumber, score: scoreOf(pick.caseNo),
      decision: pick.decision, reason: pick.reason.displayText, contrast: pick.contrast,
    })).filter((row) => row.score !== undefined && row.score >= minScore) };
  }
  return { picked: false, rows: data.cases.filter((item) => item.score >= minScore).sort((a, b) => b.score - a.score).slice(0, fallbackCount).map((item) => ({
    key: `c${item.caseNo}`, incidentId: item.incidentId, incidentNumber: item.incidentNumber, score: item.score, decision: item.decision, contrast: false,
  })) };
}

// 승인 사례의 배상비율 범위·평균. 반려 사례와 비율이 없는 결정은 뺀다.
function rateSummary(rows: Row[]) {
  const rates = rows.flatMap(({ decision }) => decision.kind === "APPROVED" && decision.rate !== null ? [decision.rate] : []);
  if (rates.length === 0) return undefined;
  const average = Math.round(rates.reduce((sum, rate) => sum + rate, 0) / rates.length);
  return { min: Math.min(...rates), max: Math.max(...rates), average, count: rates.length };
}

// 자율배상 배상비율을 정할 때 비슷한 과거 사건의 확정 결정을 참고로 보여 준다.
// 과거 배상비율은 그 사건의 확정 결정일 뿐 이 사건의 추천값이 아니다. "이 비율 적용"은 슬라이더만 옮기고 계산·결정은 직원이 한다.
export function SimilarRatePanel({ incidentId, version, canApply, currentRate, onApply }: {
  incidentId: string; version: number; canApply: boolean; currentRate: number; onApply: (rate: number) => void;
}) {
  const router = useRouter();
  const [data, setData] = useState<SimilarCases>();
  const [error, setError] = useState("");
  const sectionRef = useRef<HTMLElement>(null);
  // 담당이 아닌 과거 사건을 누르면 사건 상세로 넘어가지 않고 여기서 열람 제한 팝업을 띄운다.
  const [restricted, setRestricted] = useState<{ incidentId: number; number: string; assignee: string }>();
  const [checking, setChecking] = useState<number>();

  // 누른 사건의 담당 여부를 먼저 묻는다. 내 담당이면 사건 상세로 가고, 다른 직원 담당이면 팝업으로 안내한다.
  // 담당자가 없는 사건은 사건 상세의 "담당하기" 흐름을 쓰도록 그대로 이동한다.
  async function openCase(row: Row) {
    if (checking !== undefined) return;
    setChecking(row.incidentId);
    try {
      const target = await getEmployeeIncident(String(row.incidentId), new AbortController().signal, []);
      const assignee = target.assignment?.assignedEmployeeName;
      if (target.permissions.assignedToMe || !assignee) router.push(`/incidents/${row.incidentId}`);
      else setRestricted({ incidentId: row.incidentId, number: target.incident.incidentNumber, assignee });
    } catch (problem) {
      // 담당 여부를 못 읽었으면 사건 상세로 보낸다. 그 화면이 권한에 맞는 안내를 다시 한다.
      if (errorState(problem) === "session") router.replace("/incidents/status?state=session");
      else router.push(`/incidents/${row.incidentId}`);
    } finally {
      setChecking(undefined);
    }
  }

  useEffect(() => {
    const controller = new AbortController();
    getSimilarCases(incidentId, controller.signal).then((result) => { setData(result); setError(""); }).catch((problem: unknown) => {
      if (controller.signal.aborted) return;
      const state = errorState(problem);
      if (state === "session") router.replace("/incidents/status?state=session");
      else setError("유사 사례를 불러오지 못했습니다.");
    });
    return () => controller.abort();
  }, [incidentId, version, router]);

  // 유사사례 화면에서 #similar-rate로 돌아오면 이 칸으로 내려간다. 칸이 데이터를 받은 뒤에 그려져서
  // 주소의 앵커만으로는 브라우저가 위치를 못 찾으므로, 불러오기가 끝난 뒤 직접 스크롤한다.
  const loaded = data !== undefined || error !== "";
  useEffect(() => {
    if (!loaded || window.location.hash !== `#${similarRateAnchor}`) return;
    sectionRef.current?.scrollIntoView({ block: "start" });
    // 한 번 내려간 뒤에는 앵커를 지운다. 남겨 두면 다른 심사 탭을 갔다 올 때마다 이 칸으로 다시 끌려온다.
    window.history.replaceState(window.history.state, "", window.location.pathname + window.location.search);
  }, [loaded]);

  const { rows, picked } = data ? rowsOf(data) : { rows: [], picked: false };
  const summary = rateSummary(rows);

  // 위계: 칸 제목(카드 소제목과 같은 17px) → 핵심 숫자(승인 사례 비율 범위, 크게) → 사례 목록(사건번호·결정) → AI 설명(본문).
  return <section ref={sectionRef} id={similarRateAnchor} className={styles.panel} aria-labelledby="similar-rate-title">
    <div className={styles.head}>
      <div>
        {/* AI가 사례를 고른 경우에만 AI 표시를 붙인다. 고르기 결과가 없을 때 보이는 목록은 규칙 점수 순이라 AI 결과가 아니다.
            숫자는 AI가 만든 값이 아니라 AI가 고른 과거 사례의 확정 결정이므로 "추천"이 아니라 "참고"로 부른다. */}
        <h3 id="similar-rate-title">{picked && <span className={styles.aiLabel}>AI</span>}{picked ? "AI 참고 배상비율" : "유사 사례 참고 배상비율"}
          <span className={styles.refLabel}>참고용</span></h3>
        {data && rows.length > 0 && <p>
          {picked ? "AI가 이 사건과 흐름이 비슷한 과거 사례를 골라, 그 사례들에서 실제로 정해진 배상비율을 모았습니다."
            : "이 사건과 점수가 비슷한 과거 사례들에서 실제로 정해진 배상비율을 모았습니다."} 최종 비율은 담당자가 정합니다.
        </p>}
      </div>
      <Link href={analysisHref(incidentId, "similar")} className={styles.more}>유사 사례 전체 보기 <span aria-hidden="true">↗</span></Link>
    </div>
    {error ? <p className={styles.empty} role="alert">{error}</p>
      : !data ? <p className={styles.empty} role="status">유사 사례를 불러오는 중입니다.</p>
        : data.status === "NO_TAGGING" ? <p className={styles.empty}>AI 증빙 태깅 결과가 아직 없어 유사 사례를 찾을 수 없습니다.</p>
          : rows.length === 0 ? <p className={styles.empty}>유사도 {minScore}점 이상인 과거 결정 사례가 없습니다.</p>
            : <>
              {summary ? <div className={styles.stat}>
                <div>
                  <span>승인 사례 배상비율</span>
                  <strong>{summary.min === summary.max ? `${summary.min}%` : `${summary.min}% ~ ${summary.max}%`}</strong>
                </div>
                <dl>
                  <div><dt>평균</dt><dd>{summary.average}%</dd></div>
                  <div><dt>승인 사례</dt><dd>{summary.count}건</dd></div>
                </dl>
              </div> : <p className={styles.empty}>참고 사례 중 승인된 사례가 없습니다.</p>}
              <div className={styles.listHead}>
                <h4>참고한 유사 사례</h4>
                <span>유사도 {minScore}점 이상 · {picked ? "과거에 확정된 배상 결정과 AI가 이 사례를 고른 이유" : "과거에 확정된 배상 결정, 유사도 높은 순"}</span>
              </div>
              <ul className={styles.list}>{rows.map((row) => {
                const rate = row.decision.kind === "APPROVED" ? row.decision.rate : null;
                return <li key={row.key}>
                  <div className={styles.main}>
                    {/* 같은 탭에서 연다(직원 로그인 토큰이 탭마다 따로인 sessionStorage에 있어 새 탭은 로그인이 풀린다).
                        누르면 담당 여부를 먼저 확인하고, 다른 직원 담당이면 이동 없이 열람 제한 팝업을 띄운다(openCase). */}
                    <Link href={`/incidents/${row.incidentId}`} className={styles.caseLink} aria-busy={checking === row.incidentId}
                      aria-label={`${row.incidentNumber} 사건 상세 열기`}
                      onClick={(event) => { event.preventDefault(); void openCase(row); }}>{row.incidentNumber}<span aria-hidden="true">↗</span></Link>
                    {row.decision.kind === "APPROVED"
                      ? <Badge tone="green">지급 {rate ?? "—"}%{row.decision.amount !== null && ` · ${won(row.decision.amount)}`}</Badge>
                      : <Badge tone="red">반려{row.decision.rejectKind && ` (${rejectLabels[row.decision.rejectKind]})`}</Badge>}
                    {row.contrast && <Badge tone="gray">대조 사례</Badge>}
                    {row.score !== undefined && <span className={styles.score}>유사도 {Math.round(row.score)}</span>}
                    {rate !== null && canApply && <button type="button" className={`${css.secondary} ${css.small}`}
                      disabled={rate === currentRate} onClick={() => onApply(rate)}>{rate === currentRate ? "적용됨" : "이 비율 적용"}</button>}
                  </div>
                  {row.reason && <p className={styles.reason}><span className={styles.aiLabel}>AI</span>{row.reason}</p>}
                </li>;
              })}</ul>
            </>}
    {restricted && <AccessRequestDialog key={restricted.incidentId} {...restricted} onClose={() => setRestricted(undefined)} />}
  </section>;
}
