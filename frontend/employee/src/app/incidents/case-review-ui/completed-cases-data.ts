export type CompletedCase = {
  id: string;
  number: string;
  type: string;
  received: string;
  deadline: string;
  amount: string;
  refund: string;
  compensation: string;
  canViewReport: boolean;
};

const rows = [
  ["97", "기관 사칭", "10-24", "11-07", "4,600,000원", "제출 완료", "지급 완료", true],
  ["101", "대출 빙자", "11-09", "11-23", "11,600,000원", "반려", "반려", false],
  ["108", "메신저 피싱", "11-16", "11-30", "4,000,000원", "제출 완료", "지급 완료", true],
  ["109", "기관 사칭", "11-16", "11-30", "4,400,000원", "제출 완료", "지급 완료", false],
  ["110", "대출 빙자", "11-18", "12-02", "4,800,000원", "제출 완료", "지급 완료", true],
  ["116", "메신저 피싱", "11-22", "12-06", "3,400,000원", "제출 완료", "지급 완료", true],
  ["120", "기관 사칭", "11-22", "12-06", "6,100,000원", "반려", "신청 없음", false],
] as const;

export const completedCases: CompletedCase[] = rows.map(([id, type, received, deadline, amount, refund, compensation, canViewReport]) => ({
  id, number: `RF-2026-${id.padStart(4, "0")}`, type, received: `2026-${received}`, deadline: `2026-${deadline}`,
  amount, refund, compensation, canViewReport,
}));
