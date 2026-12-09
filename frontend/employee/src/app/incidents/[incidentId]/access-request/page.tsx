import { notFound } from "next/navigation";
import { isDemo } from "../../../employee-service";
import { demoIncidents } from "../../../incident-data";
import styles from "../../../page.module.css";
import { completedCases } from "../../case-review-ui/completed-cases-data";
import { CaseBanner, WorkspaceTitle } from "../../workspace";
import work from "../../workspace.module.css";
import { AccessRequestForm } from "./access-request-form";

export default async function AccessRequestPage({ params, searchParams }: PageProps<"/incidents/[incidentId]/access-request">) {
  const [{ incidentId }, { case: caseNumber, from }] = await Promise.all([params, searchParams]);
  if (!/^\d+$/.test(incidentId)) notFound();

  const completed = from === "completed";
  if (completed && !isDemo) notFound();
  const demoCase = !isDemo ? undefined : completed
    ? completedCases.find((row) => row.id === incidentId && !row.canViewReport)
    : demoIncidents.all.find((row) => row.id === incidentId && row.assignee && row.assignee !== "김다은");
  if (isDemo && !demoCase) notFound();
  const number = demoCase?.number ?? (typeof caseNumber === "string" && caseNumber.trim() ? caseNumber.trim() : `사건 ID ${incidentId}`);

  return (
    <main className={`${styles.main} ${work.compactPage}`}>
      <WorkspaceTitle trail={completed ? "처리 완료 사건" : "사건 조회·배정"} title="열람 권한 요청" description="업무에 필요한 자료와 요청 사유를 작성하세요." />
      <CaseBanner number={number} subtitle="열람 권한 요청 대상 사건" />
      <AccessRequestForm incidentId={incidentId} number={number} completed={completed} />
    </main>
  );
}
