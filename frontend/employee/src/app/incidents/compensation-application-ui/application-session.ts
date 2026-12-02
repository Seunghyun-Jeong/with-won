"use client";

import { saveReviewValue, useReviewValue } from "../review-ui/review-session";

export const submittedApplication = {
  version: 2,
  applicant: "김○○ · 본인 신청",
  amount: 2400000,
  purpose: "피싱으로 인한 무단이체 피해 신청",
  evidence: "이체확인증 · 은행 거래기록",
};

type ConfirmedApplication = {
  version: number;
  source: typeof submittedApplication;
};

const field = "compensation-application.confirmed";
export const staffVersion = submittedApplication.version + 1;

export function useConfirmedApplication(incidentId: string): ConfirmedApplication | undefined {
  const value = useReviewValue(incidentId, field);
  try {
    return value ? JSON.parse(value) : undefined;
  } catch {
    return undefined;
  }
}

export function confirmApplication(incidentId: string) {
  const version: ConfirmedApplication = { version: staffVersion, source: submittedApplication };
  saveReviewValue(incidentId, field, JSON.stringify(version));
}
