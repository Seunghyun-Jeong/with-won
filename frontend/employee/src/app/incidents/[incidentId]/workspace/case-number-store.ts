"use client";

import { useSyncExternalStore } from "react";

// 사이드바가 사건번호를 보여 주려고 EMP-03을 한 번 더 부르면 열람 감사 기록(VIEW)이 두 번 남는다.
// 그래서 상세 화면이 받아 온 번호를 여기에 두고 사이드바는 읽기만 한다.
const numbers = new Map<string, string>();
const listeners = new Set<() => void>();

export function setCaseNumber(incidentId: string, incidentNumber: string) {
  if (numbers.get(incidentId) === incidentNumber) return;
  numbers.set(incidentId, incidentNumber);
  listeners.forEach((listener) => listener());
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => { listeners.delete(listener); };
}

export function useCaseNumber(incidentId: string | undefined) {
  return useSyncExternalStore(subscribe, () => incidentId ? numbers.get(incidentId) : undefined, () => undefined);
}
