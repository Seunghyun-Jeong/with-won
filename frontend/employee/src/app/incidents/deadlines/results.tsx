"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { EmployeeApiError, isDemo, listEmployeeIncidents } from "../../employee-service";
import { demoDetail } from "../../figma-links";
import { fromEmployeeIncident, type Incident } from "../../incident-data";
import styles from "../../page.module.css";
import { CaseBanner, InfoCard, TextLink } from "../workspace";
import work from "../workspace.module.css";

export function DeadlineResults() {
  const [entries, setEntries] = useState<Incident[]>();
  const router = useRouter();

  useEffect(() => {
    if (isDemo) return;
    const controller = new AbortController();
    listEmployeeIncidents(new URLSearchParams({ assignmentStatus: "ASSIGNED" }), controller.signal)
      .then(({ content, employeeProfile }) => setEntries(content
        .map(fromEmployeeIncident)
        .filter((row) => row.deadline && row.assigneeId === employeeProfile.employeeId)
        .sort((a, b) => a.deadline.localeCompare(b.deadline))))
      .catch((error: unknown) => {
        if (!controller.signal.aborted) router.push(`/incidents/status?state=${error instanceof EmployeeApiError && error.status === 401 ? "session" : "error"}`);
      });
    return () => controller.abort();
  }, [router]);

  const first = entries?.[0];
  return <>
    {isDemo ? <CaseBanner subtitle="김○○ · 담당 직원 검토" /> : first && <CaseBanner number={first.number} subtitle="담당 직원 검토" />}
    <div className={work.columns}>
      <section className={work.panel}>
        <h2>기한 초과 및 임박</h2>
        {isDemo ? <>
          <div className={work.infoCard}><TextLink href="/incidents/113">RF-2026-0113 · 기한 초과</TextLink><p>추가 제출 · 12.04 · 직원 검토 대기</p></div>
          <div className={work.infoCard}><TextLink href={demoDetail}>RF-2026-0125 · 오늘 마감</TextLink><p>추가 제출 · 12.07 · 보완 대기</p></div>
          <div className={work.infoCard}><TextLink href="/incidents/143">RF-2026-0143 · D-11</TextLink><p>최초 제출 · 12.18 · 제출 대기</p></div>
        </> : entries?.length ? entries.map((row) => (
          <div key={row.id} className={work.infoCard}><TextLink href={`/incidents/${encodeURIComponent(row.id)}`}>{row.number}</TextLink>
            <p>{row.deadline.replaceAll("-", ".")}</p></div>
        )) : <p>{entries ? "표시할 사건이 없습니다." : "처리 중"}</p>}
      </section>
      <section className={work.panel}>
        <h2>기한 기준</h2>
        <InfoCard label="보완 기한" description="고객이 아직 답하지 않은 보완 요청 중 가장 이른 기한" />
        <InfoCard label="기본 기한" description="보완 요청을 보낸 날부터 14일" />
        <InfoCard label="기한 초과" description="초과 상태를 표시하고 반려는 담당 직원이 결정합니다." />
      </section>
    </div>
    <div className={styles.actions}>
      <TextLink href="/">사건 목록</TextLink>
    </div>
  </>;
}
