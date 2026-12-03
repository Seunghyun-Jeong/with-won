"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { assignDemoIncident, useDemoAssignedIds } from "../../demo-assignments";
import { assignEmployeeIncident, EmployeeApiError, isDemo } from "../../employee-service";
import styles from "../../page.module.css";
import { ActionLink, TextLink } from "../workspace";

export function AssignCaseAction({ incidentId, number, confirmation = false }: {
  incidentId: string; number?: string; confirmation?: boolean;
}) {
  const router = useRouter();
  const demoAssignedIds = useDemoAssignedIds();
  const [pending, setPending] = useState(false);
  const [failure, setFailure] = useState<{ message: string; retry: boolean }>();
  const destination = confirmation ? "/incidents/mine" : `/incidents/${encodeURIComponent(incidentId)}`;

  async function assign() {
    setPending(true);
    setFailure(undefined);
    try {
      if (isDemo) {
        if (!assignDemoIncident(incidentId)) throw new EmployeeApiError(404);
      } else {
        await assignEmployeeIncident(incidentId);
      }
      router.replace(destination);
    } catch (error) {
      const status = error instanceof EmployeeApiError ? error.status : 0;
      if (status === 401) {
        const params = new URLSearchParams({ state: "session", incidentId });
        if (number) params.set("case", number);
        router.replace(`/incidents/status?${params}`);
        return;
      }

      setPending(false);
      if (status === 409) setFailure({ message: "이미 배정됐거나 배정할 수 없는 상태입니다. 미배정 목록을 다시 확인해 주세요.", retry: false });
      else if (status === 404) setFailure({ message: "선택한 사건을 찾을 수 없습니다. 미배정 목록을 다시 확인해 주세요.", retry: false });
      else if (status === 403) setFailure({ message: "이 사건을 배정할 권한이 없습니다.", retry: false });
      else setFailure({ message: "담당 배정 요청에 실패했습니다. 잠시 후 다시 시도해 주세요.", retry: true });
    }
  }

  return <>
    {isDemo && demoAssignedIds.includes(incidentId) && !pending
      ? <ActionLink href={destination} primary>{confirmation ? "담당 사건 보기" : "내 담당 사건 열기"}</ActionLink>
      : (failure?.retry ?? true) && <button className={styles.primary} type="button" disabled={pending} onClick={() => void assign()}>
        {pending ? "배정 중…" : confirmation ? "담당" : "내 담당으로 배정"}
      </button>}
    {confirmation ? <button className={styles.button} type="button" disabled={pending} onClick={() => router.replace("/")}>거절</button>
      : <TextLink href="/incidents/unassigned">미배정 목록 다시 보기</TextLink>}
    {failure && <p role="alert">{failure.message}</p>}
  </>;
}
