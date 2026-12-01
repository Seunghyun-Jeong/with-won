export type Incident = {
  id: string;
  number: string;
  type: string;
  received: string;
  deadline: string;
  amount: string;
  analysis?: string;
  assignee?: string;
  assigneeId?: number;
  refund?: string;
  compensation?: string;
  status?: string;
  badge?: string;
};

export type IncidentView = "all" | "mine" | "unassigned";
type DemoRow = [id: number, type: string, received: string, deadline: string, amount: string, badge: string];

function demoRows(rows: DemoRow[]): Incident[] {
  return rows.map(([id, type, received, deadline, amount, badge]) => ({
    id: String(id), number: `RF-2026-${String(id).padStart(4, "0")}`, type,
    received: `2026-${received.replace(".", "-")}`, deadline: `2026-${deadline.replace(".", "-")}`,
    amount: `${amount}원`, badge,
  }));
}

const unassigned = demoRows([
  [129, "기관 사칭", "11.26", "12.10", "5,700,000", "D-3"],
  [133, "대출 빙자", "11.30", "12.14", "11,100,000", "D-7"],
  [140, "메신저 피싱", "12.01", "12.15", "3,580,000", "D-8"],
  [143, "기관 사칭", "12.04", "12.18", "100,000", "D-11"],
  [147, "메신저 피싱", "12.06", "12.20", "8,000,000", "D-13"],
  [148, "대출 빙자", "12.06", "12.20", "300,000", "D-13"],
]).map((row, index) => ({
  ...row, analysis: ["생성 완료", "생성 완료", "생성 중", "생성 완료", "생성 실패", "생성 대기"][index],
}));

const mine = demoRows([
  [113, "기관 사칭", "11.20", "12.04", "9,900,000", "3일 초과"],
  [114, "대출 빙자", "11.21", "12.05", "2,200,000", "2일 초과"],
  [116, "메신저 피싱", "11.22", "12.06", "3,400,000", "1일 초과"],
  [120, "기관 사칭", "11.22", "12.06", "6,100,000", "1일 초과"],
  [125, "대출 빙자", "11.23", "12.07", "2,650,000", "오늘 마감"],
  [126, "메신저 피싱", "11.23", "12.07", "12,300,000", "오늘 마감"],
]).map((row, index) => ({
  ...row, assignee: "김다은",
  refund: ["환급금 검토", "보완 요청", "제출 완료", "서류 검토", "보완 대기", "접수 완료"][index],
  compensation: ["보완 대기", "보완 요청", "지급 완료", "미착수", "서류 검토", "접수 완료"][index],
}));

const [first, second, third] = demoRows([
  [149, "기관 사칭", "12.07", "12.21", "1,800,000", "D-14"],
  [146, "대출 빙자", "12.06", "12.20", "1,900,000", "D-13"],
  [145, "메신저 피싱", "12.05", "12.19", "3,100,000", "D-12"],
]);

export const demoIncidents: Record<IncidentView, Incident[]> = {
  all: [
    { ...first, assignee: "정승현", analysis: "생성 완료" },
    unassigned[5], unassigned[4],
    { ...second, assignee: "이정민", analysis: "생성 중" },
    { ...third, assignee: "이지영", analysis: "생성 완료" },
    { ...mine[4], type: "기관 사칭", badge: "D-0", analysis: "생성 완료" },
  ],
  mine,
  unassigned,
};

type EmployeeIncidentApiItem = {
  incidentId: number;
  incidentNumber: string;
  status: string;
  deadline: string | null;
  assignment: { assignedEmployeeId: number | null; assignedEmployeeName: string | null };
  analysisStatus: string | null;
};

export type EmployeeIncidentListResponse = {
  employeeProfile: { employeeId: number; name: string };
  countsByStatus: Record<string, number>;
  unassignedCount: number;
  content: EmployeeIncidentApiItem[];
  pagination: { totalPages: number; totalElements: number };
};

export function fromEmployeeIncident(item: EmployeeIncidentApiItem): Incident {
  return {
    id: String(item.incidentId), number: item.incidentNumber,
    deadline: item.deadline?.slice(0, 10) ?? "", assignee: item.assignment.assignedEmployeeName ?? undefined,
    assigneeId: item.assignment.assignedEmployeeId ?? undefined,
    analysis: item.analysisStatus ?? undefined, status: item.status,
    type: "", received: "", amount: "—",
  };
}
