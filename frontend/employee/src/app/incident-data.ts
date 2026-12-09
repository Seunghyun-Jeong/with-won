export type Incident = {
  id: string;
  number: string;
  // 처리 완료 목록(completed-list.tsx)이 데모 125번 행에서만 쓴다. 전체 사건 목록에는 사기 유형 열이 없다.
  type?: string;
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
type DemoRow = [id: number, received: string, deadline: string, amount: string, badge: string];

function demoRows(rows: DemoRow[]): Incident[] {
  return rows.map(([id, received, deadline, amount, badge]) => ({
    id: String(id), number: `RF-2026-${String(id).padStart(4, "0")}`,
    received: `2026-${received.replace(".", "-")}`, deadline: `2026-${deadline.replace(".", "-")}`,
    amount: `${amount}원`, badge,
  }));
}

const unassigned = demoRows([
  [129, "11.26", "12.10", "5,700,000", "D-3"],
  [133, "11.30", "12.14", "11,100,000", "D-7"],
  [140, "12.01", "12.15", "3,580,000", "D-8"],
  [143, "12.04", "12.18", "100,000", "D-11"],
  [147, "12.06", "12.20", "8,000,000", "D-13"],
  [148, "12.06", "12.20", "300,000", "D-13"],
]).map((row, index) => ({
  ...row, analysis: ["생성 완료", "생성 완료", "생성 중", "생성 완료", "생성 실패", "생성 대기"][index],
}));

const mine = demoRows([
  [113, "11.20", "12.04", "9,900,000", "3일 초과"],
  [114, "11.21", "12.05", "2,200,000", "2일 초과"],
  [116, "11.22", "12.06", "3,400,000", "1일 초과"],
  [120, "11.22", "12.06", "6,100,000", "1일 초과"],
  [125, "11.23", "12.07", "2,650,000", "오늘 마감"],
  [126, "11.23", "12.07", "12,300,000", "오늘 마감"],
]).map((row, index) => ({
  ...row, assignee: "김다은", type: row.id === "125" ? "대출 빙자" : undefined,
  refund: ["환급금 검토", "보완 요청", "제출 완료", "서류 검토", "보완 대기", "접수 완료"][index],
  compensation: ["보완 대기", "보완 요청", "지급 완료", "미착수", "서류 검토", "접수 완료"][index],
}));

const [first, second, third] = demoRows([
  [149, "12.07", "12.21", "1,800,000", "D-14"],
  [146, "12.06", "12.20", "1,900,000", "D-13"],
  [145, "12.05", "12.19", "3,100,000", "D-12"],
]);

export const demoIncidents: Record<IncidentView, Incident[]> = {
  all: [
    { ...first, assignee: "정승현", analysis: "생성 완료" },
    unassigned[5], unassigned[4],
    { ...second, assignee: "이정민", analysis: "생성 중" },
    { ...third, assignee: "이지영", analysis: "생성 완료" },
    { ...mine[4], badge: "D-0", analysis: "생성 완료" },
  ],
  mine,
  unassigned,
};

type AnalysisStatus = "PENDING" | "RUNNING" | "DONE" | "FAILED";

type EmployeeIncidentApiItem = {
  incidentId: number;
  incidentNumber: string;
  status: string;
  deadline: string | null;
  assignment: { assignedEmployeeId: number | null; assignedEmployeeName: string | null };
  analysisStatus: AnalysisStatus | null;
  submittedAt: string | null;
  fraudType?: string | null;
  damageAmount: number | null;
  applications: { applicationType: string; status: string }[];
  customerMaskedName?: string | null;
};

export type EmployeeIncidentListItem = EmployeeIncidentApiItem;

export type EmployeeIncidentListResponse = {
  employeeProfile: { employeeId: number; name: string };
  countsByStatus: Record<string, number>;
  urgentCount: number;
  unassignedCount: number;
  content: EmployeeIncidentApiItem[];
  pagination: { totalPages: number; totalElements: number };
};

const analysisLabels: Record<AnalysisStatus, string> = {
  PENDING: "생성 대기", RUNNING: "생성 중", DONE: "생성 완료", FAILED: "생성 실패",
};

// applications.status 한국어 이름. Application.java가 아직 쓰는 옛 값(REVIEW 등)도 넣었다. 없는 값은 원래 값을 그대로 보여 준다.
const applicationStatusLabels: Record<string, string> = {
  DRAFT: "임시 저장", SUBMITTED: "서류 제출", DOC_REVIEW: "서류 검토", SUPPLEMENT_REQUESTED: "보완 요청", REJECTED: "반려",
  FSS_SUBMITTED: "금감원 이관",
  REFUND_CONFIRMED: "환급금 확정", OBJECTION_PERIOD: "이의제기 기간", CLAIM_EXTINGUISHED: "채권 소멸",
  REFUND_NOTIFIED: "환급금 통지", BRANCH_PAID: "영업점 지급 완료 수신", REFUNDED: "환급 완료",
  TX_CONFIRMED: "피해거래 확정", UNDER_REVIEW: "심사 중", WAITING_REFUND_RESULT: "환급 결과 대기",
  CALCULATING: "배상액 계산", DECIDED: "최종 결정", PAID: "지급", CLOSED: "종결",
  REVIEW: "심사 중", AWAITING_SUPPLEMENT: "보완 대기", WITHDRAWN: "철회",
  APPROVED: "배상 승인", PAYOUT_PENDING: "배상 대기", COMPLETED: "배상 완료",
};

// 백엔드 결정·확정 API는 신청 상태를 검사하지 않아 자율배상 화면들이 이 목록으로 막는다.
export const compensationClosedStatuses = ["APPROVED", "PAYOUT_PENDING", "COMPLETED", "REJECTED", "WITHDRAWN"];

// 백엔드 결정 API는 신청 상태를 검사하지 않아 환급 화면들이 이 목록으로 막는다.
// 금감원 제출 뒤 결정은 끝났고, 환급금 확정·영업점 지급 완료 응답을 기다린다.
export const refundAfterSubmissionStatuses = ["FSS_SUBMITTED", "REFUND_CONFIRMED", "BRANCH_PAID", "OBJECTION_PERIOD", "CLAIM_EXTINGUISHED", "REFUND_NOTIFIED", "REFUNDED"];
export const refundClosedStatuses = ["REJECTED", "WITHDRAWN"];

export function applicationStatusLabel(status: string | undefined) {
  return status && (applicationStatusLabels[status] ?? status);
}

function applicationStatus(item: EmployeeIncidentApiItem, applicationType: "REFUND" | "COMPENSATION") {
  return applicationStatusLabel(item.applications.find((application) => application.applicationType === applicationType)?.status);
}

export function fromEmployeeIncident(item: EmployeeIncidentApiItem): Incident {
  return {
    id: String(item.incidentId), number: item.incidentNumber,
    deadline: item.deadline?.slice(0, 10) ?? "", assignee: item.assignment.assignedEmployeeName ?? undefined,
    assigneeId: item.assignment.assignedEmployeeId ?? undefined,
    analysis: item.analysisStatus ? analysisLabels[item.analysisStatus] : undefined, status: item.status,
    received: item.submittedAt?.slice(0, 10) ?? "",
    amount: item.damageAmount === null ? "—" : `${item.damageAmount.toLocaleString("ko-KR")}원`,
    refund: applicationStatus(item, "REFUND"), compensation: applicationStatus(item, "COMPENSATION"),
  };
}
