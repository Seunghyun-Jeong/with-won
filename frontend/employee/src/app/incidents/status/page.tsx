import styles from "../../page.module.css";
import { ActionLink, CaseBanner, InfoCard, TextLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";

export default async function StatusPage({ searchParams }: PageProps<"/incidents/status">) {
  const query = await searchParams;
  const state = typeof query.state === "string" ? query.state : "";
  const number = typeof query.case === "string" ? query.case : undefined;
  return (
    <main className={`${styles.main} ${work.compactPage}`}>
      <WorkspaceTitle trail="직원 업무 / 공통 상태" title="처리 중 및 예외 상태" description="작업을 계속하기 전에 상태와 다음 동작을 확인합니다." />
      <CaseBanner number={number} subtitle="김○○ · 담당 직원 검토" />
      <div className={work.columns}>
        <section className={work.panel}>
          <h2>접근 및 담당 배정</h2>
          <InfoCard label="자기 배정 실패" description={state === "assignment" ? "선택한 사건의 담당 배정 결과를 확인하세요. 선점 충돌 시 목록을 새로고침해 주세요." : "담당 배정 결과를 확인하세요."} active={state === "assignment"} />
          <InfoCard label="비담당자" description="상세 정보는 제한되며 수정할 수 없습니다." active={state === "access"} />
          <InfoCard label="세션 만료" description="세션이 만료되었습니다. 다시 로그인해 주세요." active={state === "session"} />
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
        {state === "session" ? <><ActionLink href="/login" primary>다시 로그인</ActionLink><TextLink href="/">사건 목록</TextLink></> :
          <><ActionLink href={state === "assignment" ? "/incidents/unassigned" : "/"} primary>
            {state === "assignment" ? "미배정 목록 다시 보기" : "사건 목록"}
          </ActionLink><TextLink href="/login">직원 로그인</TextLink></>}
      </div>
    </main>
  );
}
