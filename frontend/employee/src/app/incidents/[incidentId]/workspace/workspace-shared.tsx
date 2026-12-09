"use client";

import { useRouter } from "next/navigation";
import { useState, type ReactNode } from "react";
import {
  conflictMessage, EmployeeApiError, errorState, type IncidentAnalysis, type IncidentSummary,
} from "../../../employee-service";
import type { ReviewData } from "../../review-ui/live-analysis";
import css from "./case-workspace.module.css";

export type CaseData = {
  incidentId: string;
  summary: IncidentSummary;
  analysis?: IncidentAnalysis;
  documents?: ReviewData;
  analysisError: string;
  // 사건 상세(EMP-03)와 분석(EMP-05)을 함께 다시 읽는다. 저장 뒤 사건 version이 바뀌므로 꼭 부른다.
  reload: () => void;
  // 사건 상세만 다시 읽는다. 외부 응답(금감원·영업점)을 기다리며 주기적으로 확인할 때 분석까지 매번 읽지 않으려고 따로 둔다.
  reloadSummary: () => void;
  openSupplement: () => void;
};

export type Tone = "green" | "amber" | "red" | "gray" | "blue" | "purple";

export function Badge({ tone, children }: { tone: Tone; children: ReactNode }) {
  return <span className={css.badge} data-tone={tone}>{children}</span>;
}

// AI가 만든 내용임을 글자 대신 작은 표시로 알린다. 제목 앞(heading)과 설명 줄 앞에서 같은 모양을 쓴다.
export function AiBadge({ heading = false }: { heading?: boolean }) {
  return <span className={css.aiBadge} data-heading={heading || undefined}>AI</span>;
}

export function PageTitle({ title, description, action }: {
  title: string; description: string; action?: ReactNode;
}) {
  return <div className={css.titleRow}>
    <div>
      <h1>{title}</h1>
      <p>{description}</p>
    </div>
    {action}
  </div>;
}

type Flash = { text: string; error: boolean };

export function Message({ message }: { message?: Flash }) {
  if (!message) return null;
  return <p className={css.message} data-tone={message.error ? "error" : undefined} role={message.error ? "alert" : "status"}>{message.text}</p>;
}

// 저장 요청 공통 처리. 409(사건 버전 충돌)는 최신 상태를 다시 읽고 다시 확인하라고 안내한다.
export function useMutation(onConflict: () => void) {
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<Flash>();

  async function run(action: () => Promise<unknown>, done: string) {
    if (busy) return false;
    setBusy(true);
    setMessage(undefined);
    try {
      await action();
      setMessage({ text: done, error: false });
      return true;
    } catch (problem) {
      const status = problem instanceof EmployeeApiError ? problem.status : 0;
      if (status === 409) {
        setMessage({ text: conflictMessage, error: true });
        onConflict();
      } else if (status === 400 || status === 422) {
        setMessage({ text: "입력 내용이나 진행 단계를 확인해 주세요. 지금 상태에서는 저장할 수 없습니다.", error: true });
      } else if (errorState(problem) === "session") {
        router.replace("/incidents/status?state=session");
      } else if (errorState(problem) === "access") {
        setMessage({ text: "담당 직원만 처리할 수 있습니다.", error: true });
      } else {
        setMessage({ text: "저장하지 못했습니다. 잠시 후 다시 시도해 주세요.", error: true });
      }
      return false;
    } finally {
      setBusy(false);
    }
  }

  return { busy, message, run, setMessage };
}

export function won(amount: number) {
  return `${amount.toLocaleString("ko-KR")}원`;
}

// 카드의 큰 숫자는 만원 단위로 줄여 보여 준다. 만원으로 나누어떨어지지 않으면 원 단위 그대로 둔다.
export function shortWon(amount: number) {
  return amount % 10_000 === 0 && amount !== 0 ? `${(amount / 10_000).toLocaleString("ko-KR")}만원` : won(amount);
}

export function formatDateTime(value: string | null | undefined) {
  return value ? value.slice(0, 16).replace("T", " ").replaceAll("-", ".") : "—";
}

export function applicationOf(summary: IncidentSummary, type: "REFUND" | "COMPENSATION") {
  return summary.applications?.find((app) => app.applicationType === type);
}
