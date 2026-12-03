import styles from "../../page.module.css";
import { demoIncidents } from "../../incident-data";
import { isDemo } from "../../employee-service";
import { ActionLink, CaseBanner, InfoCard, TextLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { AssignCaseAction } from "./assign-case-action";
import css from "./status.module.css";

const accessOptions = [
  { value: "assignment", label: "자기 배정 실패", description: "담당 배정 결과를 확인하세요.",
    selectedDescription: "선택한 사건의 담당 배정 결과를 확인하세요. 선점 충돌 시 목록을 새로고침해 주세요." },
  { value: "access", label: "비담당자", description: "상세 정보는 제한되며 수정할 수 없습니다." },
  { value: "session", label: "세션 만료", description: "세션이 만료되었습니다. 다시 로그인해 주세요." },
] as const;

export default async function StatusPage({ searchParams }: PageProps<"/incidents/status">) {
  const query = await searchParams;
  const state = typeof query.state === "string" ? query.state : "";
  const requestedId = typeof query.incidentId === "string" && /^\d+$/.test(query.incidentId) ? query.incidentId : undefined;
  const requestedNumber = typeof query.case === "string" ? query.case : undefined;
  const demoRow = isDemo ? demoIncidents.unassigned.find((row) =>
    requestedId ? row.id === requestedId : row.number === requestedNumber
  ) : undefined;
  const incidentId = isDemo ? demoRow?.id : requestedId;
  const number = demoRow?.number ?? requestedNumber;

  if (state === "assign") {
    return (
      <main className={`${styles.main} ${work.compactPage}`}>
        <WorkspaceTitle trail="사건 조회·배정" title="담당 배정 확인" />
        {number && <CaseBanner number={number} subtitle="배정 대상 사건" />}
        <section className={`${work.panel} ${css.confirmation}`} aria-labelledby="assignment-heading">
          <h2 id="assignment-heading">이 사건을 담당하시겠습니까?</h2>
          {incidentId ? <>
            <p>담당하면 내 담당 사건 목록에 추가됩니다.</p>
            <div className={styles.actions}>
              <AssignCaseAction key={incidentId} incidentId={incidentId} number={number} confirmation />
            </div>
          </> : <>
            <p role="alert">선택한 사건을 찾을 수 없습니다.</p>
            <div className={styles.actions}><ActionLink href="/">전체 사건 목록</ActionLink></div>
          </>}
        </section>
      </main>
    );
  }

  const canAssign = !!incidentId && state === "assignment";
  return (
    <main className={`${styles.main} ${work.compactPage}`}>
      <WorkspaceTitle trail="직원 업무 / 공통 상태" title="처리 중 및 예외 상태"
        description="작업을 계속하기 전에 상태와 다음 동작을 확인합니다." />
      <CaseBanner number={number} subtitle="김○○ · 담당 직원 검토" />
      <div className={work.columns}>
        <section className={work.panel}>
          <h2 id="access-status-heading">접근 및 담당 배정</h2>
          <form action="/incidents/status" method="get" aria-labelledby="access-status-heading" className={css.options}>
            {number && <input type="hidden" name="case" value={number} />}
            {incidentId && <input type="hidden" name="incidentId" value={incidentId} />}
            {accessOptions.map((option) => {
              const selected = state === option.value;
              return (
                <button key={option.value} type="submit" name="state" value={option.value}
                  className={`${work.infoCard} ${css.option}`} aria-pressed={selected}>
                  <strong>{option.label}</strong>
                  <span>{selected && "selectedDescription" in option ? option.selectedDescription : option.description}</span>
                </button>
              );
            })}
          </form>
        </section>
        <section className={work.panel}>
          <h2>저장 및 분석</h2>
          <InfoCard label="저장 중" description="저장하는 동안 버튼을 비활성화하고 결과를 기다립니다." />
          <InfoCard label="버전 충돌" description="변경된 최신 데이터를 불러온 뒤 다시 검토해 주세요." />
          <InfoCard label="AI 분석 중" description="원본 열람과 다른 업무를 계속할 수 있습니다." />
          <InfoCard label="최종 결정 실패" description="최신 처리 상태를 확인하고 결정 화면에서 다시 시도해 주세요." active={state === "error"} />
        </section>
      </div>
      <div className={styles.actions}>
        {canAssign ? <AssignCaseAction key={incidentId} incidentId={incidentId} number={number} /> :
          state === "session" ? <><ActionLink href="/login" primary>다시 로그인</ActionLink><TextLink href="/">사건 목록</TextLink></> :
          <><ActionLink href={state === "assignment" ? "/incidents/unassigned" : "/"} primary>
            {state === "assignment" ? "미배정 목록 다시 보기" : "사건 목록"}
          </ActionLink><TextLink href="/login">직원 로그인</TextLink></>}
      </div>
    </main>
  );
}
