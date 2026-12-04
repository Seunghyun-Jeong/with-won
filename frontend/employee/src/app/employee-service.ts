import type { EmployeeIncidentListResponse } from "./incident-data";

export const isDemo = process.env.NEXT_PUBLIC_EMPLOYEE_API_ENABLED !== "true";
const tokenKey = "withwon.employee.accessToken";

export class EmployeeApiError extends Error {
  constructor(readonly status: number) {
    super(`Employee API: ${status}`);
  }
}

export async function employeeRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  const token = sessionStorage.getItem(tokenKey);
  const headers = new Headers(init.headers);
  if (token) headers.set("Authorization", `Bearer ${token}`);
  const response = await fetch(`/api/v1/${path}`, { ...init, headers });
  if (!response.ok) throw new EmployeeApiError(response.status);
  if (response.status === 204) return undefined as T;
  return response.json();
}

export type RefundResult = {
  fraudBankCode: string; fraudAccountNumber: string; refundAmount: number; noticeDate: string; versionNo: number;
};

export type IncidentSummary = {
  incident: { incidentId: number; incidentNumber: string; status: string; submittedAt: string | null };
  version: number;
  permissions: { assignedToMe: boolean; canEdit: boolean; canApprove: boolean };
  damageSummary?: { claimedAmount: number; claimedCount: number; confirmedAmount: number; confirmedCount: number } | null;
  // 담당이 아닌 직원에게는 null로 온다.
  applications?: { applicationId: number; applicationType: "REFUND" | "COMPENSATION"; status: string }[] | null;
  // 등록된 계좌별 환급 결과. 담당 여부와 상관없이 항상 온다.
  refund?: RefundResult[];
  notes?: { noteId: number; employeeId: number; content: string; createdAt: string }[] | null;
  // 신청서 제출본. 신청 id 오름차순, versionNo 내림차순으로 온다. formData는 JSON 문자열이다.
  applicationFormVersions?: {
    formVersionId: number; applicationId: number; versionNo: number; versionType: string; formData: string; schemaVersion: string;
  }[] | null;
  // 보완 요청 이력(include=SUPPLEMENTS). 최신순이고 답변은 제출 시각 오름차순이다.
  supplementRequests?: SupplementRequestSummary[] | null;
};

export type SupplementRequestSummary = {
  requestId: number; status: string; refundTarget: boolean; compensationTarget: boolean;
  dueAt: string | null; sentAt: string | null; message: string; requestedItems: string[];
  responses: {
    responseId: number; message: string | null; submittedAt: string;
    evidenceFiles: { evidenceFileId: number; evidenceVersionId: number; fileName: string; documentType: string }[];
  }[];
};

export const conflictMessage = "다른 곳에서 사건이 바뀌었습니다. 다시 불러왔으니 확인 후 다시 저장해 주세요.";

export function getEmployeeIncident(incidentId: string, signal: AbortSignal, include: "NOTES" | "APPLICATION_VERSIONS" | "SUPPLEMENTS" = "NOTES") {
  return employeeRequest<IncidentSummary>(`employee/incidents/${encodeURIComponent(incidentId)}?include=${include}`, { signal });
}

export type ConfirmedTransaction = {
  transactionId: number; amount: number; occurredAt: string; counterpartyBank: string | null; counterpartyAccount: string | null;
};
export type AvailableTransaction = ConfirmedTransaction & {
  // 이 사건의 검토 상태. 사건에 올라온 적 없는 거래는 null이다.
  reviewStatus: "PENDING" | "CONFIRMED" | "REJECTED" | null;
  reservedByOtherIncident: boolean;
};
export type TransactionReviewData = {
  availableTransactions: AvailableTransaction[]; confirmedTransactions: ConfirmedTransaction[]; confirmedDamageAmount: number;
};

export function getTransactionReviewData(incidentId: string, signal: AbortSignal) {
  return employeeRequest<TransactionReviewData>(
    `employee/incidents/${encodeURIComponent(incidentId)}/review-data?section=TRANSACTION`, { signal, cache: "no-store" });
}

export function confirmTransactions(incidentId: string, body: { transactionIds: number[]; reason: string; version: number }) {
  return employeeRequest<{ confirmedTransactions: ConfirmedTransaction[]; confirmedDamageAmount: number; version: number }>(
    `employee/incidents/${encodeURIComponent(incidentId)}/confirmed-transactions`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
}

export type Finding = { displayText: string; status: string; evidence: { quote: string; verified: boolean }[] };
export type IncidentAnalysis = {
  jobs: { jobId: number; jobType: string; jobStatus: string; failureReason: string | null }[];
  versions: { analysisVersionId: number; versionNo: number; jobType: string; createdAt: string }[];
  summary: { analysisVersionId: number; data: { sentences: Finding[]; checks: Finding[] } } | null;
  events: {
    id: number; occurredAt: string | null; timePrecision: string | null; description: string;
    excluded: boolean; sourceType: string; evidenceData: { status: string } | null;
  }[];
  discrepancies: { discrepancyId: string; aiValue: string; aiStatus: string; reviewStatus: string }[];
};

export function getIncidentAnalysis(incidentId: string, signal: AbortSignal) {
  return employeeRequest<IncidentAnalysis>(`employee/incidents/${encodeURIComponent(incidentId)}/analysis`, { signal });
}

// 사람이 다시 봐야 하는 항목 수. 상단 "확인 필요" 칸의 기준이 한 곳에 있도록 여기서만 센다.
export function countNeedsCheck({ summary, events, discrepancies }: IncidentAnalysis) {
  const unverified = ({ status }: Finding) => status !== "VERIFIED";
  return (summary?.data.sentences.filter(unverified).length ?? 0)
    + (summary?.data.checks.filter(unverified).length ?? 0)
    + events.filter(({ excluded, evidenceData }) => !excluded && evidenceData && evidenceData.status !== "VERIFIED").length
    + discrepancies.filter(({ reviewStatus }) => reviewStatus === "OPEN").length;
}

export function errorState(error: unknown) {
  const status = error instanceof EmployeeApiError ? error.status : 0;
  return status === 401 ? "session" : status === 403 ? "access" : "error";
}

export async function listEmployeeIncidents(filters: URLSearchParams, signal: AbortSignal) {
  const query = new URLSearchParams(filters);
  query.set("size", "100");
  const loadPage = (page: number) => {
    query.set("page", String(page));
    return employeeRequest<EmployeeIncidentListResponse>(`employee/incidents?${query}`, { signal, cache: "no-store" });
  };
  const first = await loadPage(0);
  const items = [...first.content];
  for (let page = 1; page < first.pagination.totalPages; page++) {
    const next = await loadPage(page);
    items.push(...next.content);
  }
  return { ...first, content: items };
}

export async function countMyEmployeeIncidents(signal: AbortSignal) {
  const query = new URLSearchParams({ assignmentStatus: "ASSIGNED", sort: "id,asc" });
  const data = await listEmployeeIncidents(query, signal);
  return countAssignedToEmployee(data);
}

export function countAssignedToEmployee({ content, employeeProfile }: EmployeeIncidentListResponse) {
  return content.filter(({ assignment }) => assignment.assignedEmployeeId === employeeProfile.employeeId).length;
}

export function assignEmployeeIncident(incidentId: string) {
  return employeeRequest(`employee/incidents/${encodeURIComponent(incidentId)}/assign`, { method: "POST" });
}

export async function login(loginId: string, password: string) {
  if (isDemo) return;
  const { accessToken } = await employeeRequest<{ accessToken: string }>("auth/employee/login", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ loginId, password }),
  });
  sessionStorage.setItem(tokenKey, accessToken);
}

export async function logout() {
  try {
    if (!isDemo) await employeeRequest("auth/logout", { method: "POST" });
  } finally {
    sessionStorage.removeItem(tokenKey);
  }
}

export type RefundDecisionType = "SUBMIT_TO_FSS" | "REJECT";
export type DecisionType = RefundDecisionType | "APPROVE";
export type DecisionResponse = {
  decisionId: number; applicationStatus: string; compensationAmount: number | null; depositTransactionId: number | null;
  incidentStatus: string; version: number;
};

// 자율배상 승인(APPROVE)만 calculationId를 보낸다.
export function decideApplication(applicationId: number, idempotencyKey: string, body: {
  decisionType: DecisionType; calculationId?: number; reason: string; publicReason: string; version: number;
}) {
  return employeeRequest<DecisionResponse>(
    `employee/applications/${applicationId}/decision`, {
      method: "POST",
      headers: { "Content-Type": "application/json", "Idempotency-Key": idempotencyKey },
      body: JSON.stringify(body),
    });
}

// dueDate는 YYYY-MM-DD면 그날 끝까지를 기한으로 보낸다. 없으면 서버 기본값(14일)이다.
export function createSupplementRequest(incidentId: string, idempotencyKey: string, body: {
  applicationIds: number[]; title: string; message: string; requestedItems: string[]; dueDate?: string; version: number;
}) {
  const { dueDate, ...rest } = body;
  return employeeRequest<unknown>(
    `employee/incidents/${encodeURIComponent(incidentId)}/supplement-requests`, {
      method: "POST",
      headers: { "Content-Type": "application/json", "Idempotency-Key": idempotencyKey },
      body: JSON.stringify(dueDate ? { ...rest, dueDate: `${dueDate}T23:59:59` } : rest),
    });
}

export function saveRefundResults(incidentId: string, body: {
  refundResults: Omit<RefundResult, "versionNo">[]; version: number;
}) {
  return employeeRequest<{ registeredCount: number; requiredCount: number; completed: boolean; compensationStatus: string; version: number }>(
    `employee/incidents/${encodeURIComponent(incidentId)}/refund-results`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
}

export type CheckStatus = "APPLIES" | "NOT_APPLIES" | "NEEDS_CHECK";
export type CheckItemReference = {
  text: string; displayText: string; status: string; evidence: { quote: string; verified: boolean }[];
  unknownLabels: string[]; unverifiedAmounts: string[];
};
export type CheckItemLine = {
  itemCode: string; kind: string; scope: "INCIDENT" | "TX"; name: string; transactionId: number | null;
  incidentTransactionId: number | null; suggestedStatus: CheckStatus; employeeStatus: CheckStatus | null;
  answer: string | null; answerMismatch: boolean; references: CheckItemReference[];
};
export type CompensationCheckItems = { schemaVersion: string; checkItems: CheckItemLine[]; customerAnswers: Record<string, string> };

export function getCompensationCheckItems(applicationId: number, signal: AbortSignal) {
  return employeeRequest<CompensationCheckItems>(`employee/applications/${applicationId}/compensation/check-items`, {
    signal, cache: "no-store",
  });
}

export type CompensationReviewBody = {
  items: { itemCode: string; incidentTransactionId: number | null; employeeResult: CheckStatus; reason: string }[];
  complete: boolean; reason: string; version: number;
};
export type CompensationReviewResult = {
  updatedItems: { itemCode: string; incidentTransactionId: number | null; employeeResult: CheckStatus }[];
  eligibleDamageAmount: number; excludedDamageAmount: number; refundResultsCompleted: boolean; status: string; version: number;
};

export function saveCompensationReview(applicationId: number, body: CompensationReviewBody) {
  return employeeRequest<CompensationReviewResult>(`employee/applications/${applicationId}/compensation/review`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export function confirmApplicationForm(applicationId: number, body: { formVersionId: number; reason: string; version: number }) {
  return employeeRequest<{ confirmedFormVersionId: number; formReviewStatus: string; version: number }>(
    `employee/applications/${applicationId}/confirm`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
}

export type CompensationCalculation = {
  calculationId: number; calculationVersion: number; policyVersion: string; eligibleAmount: number; allocatedRefund: number;
  baseAmount: number; rate: number; compensationAmount: number;
  accountCalculations: {
    fraudBankCode: string; fraudAccountNumber: string; damageAmount: number; targetAmount: number; refundAmount: number;
    allocatedRefund: number; baseAmount: number;
  }[];
  sourceIncidentVersion: number; version: number;
};

export function calculateCompensation(applicationId: number, body: { rate: number; version: number }) {
  return employeeRequest<CompensationCalculation>(`employee/applications/${applicationId}/compensation/calculation`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}
