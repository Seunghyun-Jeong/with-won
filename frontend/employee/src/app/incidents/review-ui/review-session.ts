"use client";

import { useSyncExternalStore } from "react";

const eventName = "withwon:review-change";

function subscribe(listener: () => void) {
  window.addEventListener(eventName, listener);
  window.addEventListener("storage", listener);
  return () => {
    window.removeEventListener(eventName, listener);
    window.removeEventListener("storage", listener);
  };
}

function reviewKey(incidentId: string, field: string) {
  return `withwon.employee.review.${incidentId}.${field}`;
}

export function useReviewValue(incidentId: string, field: string) {
  return useSyncExternalStore(subscribe, () => readReviewValue(incidentId, field), () => "");
}

export function readReviewValue(incidentId: string, field: string) {
  return sessionStorage.getItem(reviewKey(incidentId, field)) ?? "";
}

export function saveReviewValue(incidentId: string, field: string, value: string) {
  sessionStorage.setItem(reviewKey(incidentId, field), value);
  window.dispatchEvent(new Event(eventName));
}

export function useReviewDraft(incidentId: string, field: string) {
  const value = useReviewValue(incidentId, field);
  return [value, (next: string) => saveReviewValue(incidentId, field, next)] as const;
}
