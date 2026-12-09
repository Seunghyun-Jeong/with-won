import type { EmployeeIncidentListResponse } from "./incident-data";

export const isDemo = process.env.NEXT_PUBLIC_EMPLOYEE_API_ENABLED !== "true";
const tokenKey = "withwon.employee.accessToken";

export class EmployeeApiError extends Error {
  // serverMessage는 서버가 담당자에게 보여 주라고 내려 준 문구, code는 원인을 가리는 오류 코드(둘 다 있을 때만)다.
  constructor(readonly status: number, readonly serverMessage?: string, readonly code?: string) {
    super(`Employee API: ${status}`);
  }
}

// 로그인 요청엔 토큰을 붙이지 않는다. 이전 세션에서 남은 만료/무효 토큰이 섞여 들어가면
// 백엔드 JWT 필터가 로그인 요청 자체를 401로 막아버린다.
const NO_AUTH_PATHS = ["auth/employee/login"];

// JSON 요청, PDF 받기, 증빙 원본 받기가 토큰, 헤더, 오류 처리를 같이 쓰도록 Response까지만 만든다.
export function employeeAuthorization(): string | undefined {
  const token = sessionStorage.getItem(tokenKey);
  return token ? `Bearer ${token}` : undefined;
}

export function clearEmployeeSession() {
  sessionStorage.removeItem(tokenKey);
}

async function employeeFetch(path: string, init: RequestInit) {
  const headers = new Headers(init.headers);
  const authorization = NO_AUTH_PATHS.includes(path) ? undefined : employeeAuthorization();
  if (authorization) headers.set("Authorization", authorization);
  const response = await fetch(`/api/v1/${path}`, { ...init, headers });
  if (!response.ok) {
    if (response.status === 401 && authorization && authorization === employeeAuthorization()) {
      clearEmployeeSession();
      window.location.replace("/login");
    }
    const body: unknown = await response.json().catch(() => undefined);
    const message = typeof body === "object" && body !== null && "message" in body ? body.message : undefined;
    const code = typeof body === "object" && body !== null && "code" in body ? body.code : undefined;
    throw new EmployeeApiError(response.status, typeof message === "string" && message ? message : undefined,
      typeof code === "string" ? code : undefined);
  }
  return response;
}

export async function employeeRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  const response = await employeeFetch(path, init);
  if (response.status === 204) return undefined as T;
  return response.json();
}

export type RefundResult = {
  fraudBankCode: string; fraudAccountNumber: string; refundAmount: number; noticeDate: string; versionNo: number;
};

export type IncidentSummary = {
  incident: { incidentId: number; incidentNumber: string; status: string; submittedAt: string | null; closedAt: string | null };
  version: number;
  // canView는 담당자이거나 승인된 열람 권한이 있을 때 true다. 열람 권한자는 canEdit와 canApprove가 false다.
  permissions: { assignedToMe: boolean; canView: boolean; canEdit: boolean; canApprove: boolean };
  // 열람 권한으로 보는 응답에만 온다(YYYY-MM-DD).
  viewUntil?: string | null;
  // 담당자 이름은 비담당에게도 온다. 백엔드가 아직 이 필드를 주지 않는 버전이면 없다.
  assignment?: { assignedEmployeeId: number | null; assignedEmployeeName: string | null; assignedAt: string | null };
  // 아래 세 값은 담당이 아닌 직원에게는 null로 온다.
  customerProfile?: { customerId: number; name: string; phone: string; maskedDebitAccounts?: string[] } | null;
  analysisSummary?: { versionNo: number; reviewStatus: string } | null;
  deadline?: string | null;
  damageSummary?: { claimedAmount: number; claimedCount: number; confirmedAmount: number; confirmedCount: number } | null;
  // 담당이 아닌 직원에게는 null로 온다.
  applications?: { applicationId: number; applicationType: "REFUND" | "COMPENSATION"; status: string; terminal: boolean }[] | null;
  // 등록된 계좌별 환급 결과. 담당 여부와 상관없이 항상 온다.
  refund?: RefundResult[];
  refundBranchNotified?: boolean;
  // 자율배상 영업점 지급 완료 수신 여부. 담당자가 절차를 종료하기 전까지 신청 상태는 PAYOUT_PENDING으로 남는다.
  compensationBranchPaid?: boolean;
  notes?: { noteId: number; employeeId: number; content: string; createdAt: string }[] | null;
  // 신청서 제출본. 신청 id 오름차순, versionNo 내림차순으로 온다. formData는 JSON 문자열이다.
  applicationFormVersions?: {
    formVersionId: number; applicationId: number; versionNo: number; versionType: string; formData: string; schemaVersion: string;
  }[] | null;
  // 보완 요청 이력(include=SUPPLEMENTS). 최신순이고 답변은 제출 시각 오름차순이다.
  supplementRequests?: SupplementRequestSummary[] | null;
  // 결정 이력(include=DECISIONS). 신청 id 오름차순, 같은 신청은 versionNo 내림차순이다. 담당이 아니면 빈 목록이다.
  decisions?: DecisionSummary[];
  // 보고서 버전 목록(include=REPORTS)과 reportId로 고른 버전 내용. 담당이 아니면 빈 목록과 null이다.
  reports?: ReportSummary[];
  reportDetail?: ReportDetail | null;
};

export type IncidentNote = NonNullable<IncidentSummary["notes"]>[number];

export type DecisionSummary = {
  decisionId: number; applicationId: number; versionNo: number; decisionType: string;
  noticeText: string | null; reason: string; amount: number | null; decidedAt: string; previousDecisionId: number | null;
};

export type ReportSummary = { reportId: number; versionNo: number; status: string; confirmedAt: string | null };
// sections는 { heading, content }[]을 담은 JSON 문자열이다.
export type ReportDetail = ReportSummary & { sections: string };

export type SupplementRequestSummary = {
  requestId: number; status: string; refundTarget: boolean; compensationTarget: boolean;
  dueAt: string | null; sentAt: string | null; message: string; requestedItems: string[];
  responses: {
    responseId: number; message: string | null; submittedAt: string;
    evidenceFiles: { evidenceFileId: number; evidenceVersionId: number; fileName: string; documentType: string }[];
  }[];
};

// 고객이 서류에서 읽은 값을 확인하며 고친 결과. 확인하지 않았으면 null이다. ocrValue는 서류에서 읽은 원래 값이다.
export type CustomerConfirmation = {
  confirmedAt: string;
  fields: { key: string; label: string; value: string; edited: boolean; ocrValue: string | null }[];
};

export const conflictMessage = "다른 곳에서 사건이 바뀌었습니다. 다시 불러왔으니 확인 후 다시 저장해 주세요.";

export type IncidentInclude = "NOTES" | "APPLICATION_VERSIONS" | "SUPPLEMENTS" | "DECISIONS" | "REPORTS";

export function getEmployeeIncident(incidentId: string, signal: AbortSignal, include: IncidentInclude[] = ["NOTES"], reportId?: number) {
  const query = new URLSearchParams(include.map((value) => ["include", value]));
  if (reportId !== undefined) query.set("reportId", String(reportId));
  return employeeRequest<IncidentSummary>(`employee/incidents/${encodeURIComponent(incidentId)}?${query}`, { signal, cache: "no-store" });
}

// 최신 보고서는 versionNo가 가장 큰 행이다.
export function latestReport(reports: ReportSummary[]) {
  return reports.reduce<ReportSummary | undefined>((latest, report) => !latest || report.versionNo > latest.versionNo ? report : latest, undefined);
}

// 개인정보를 가린 사본이 아직 없을 때 서버가 409와 함께 주는 코드.
export const maskedCopyNotReadyCode = "MASKED_COPY_NOT_READY";

export function isMaskedCopyNotReady(reason: unknown) {
  return reason instanceof EmployeeApiError && reason.status === 409 && reason.code === maskedCopyNotReadyCode;
}

// EMP-12는 Authorization 헤더가 있어야 받으므로 주소를 img, iframe에 바로 넣지 않고 blob으로 받아 object URL로 보여 준다.
// 개인정보를 가린 사본을 받는다. 원본(original=true, 서버가 VIEW_ORIGINAL로 기록)은 원본 화면을 정한 뒤 붙인다.
export async function downloadEvidence(incidentId: string, evidenceFileId: number, evidenceVersionId: number, signal: AbortSignal) {
  const response = await employeeFetch(
    `employee/incidents/${encodeURIComponent(incidentId)}/evidences/${evidenceFileId}/content?evidenceVersionId=${evidenceVersionId}`, { signal });
  return response.blob();
}

// 근거 줄의 원본 위치. bbox는 쪽 크기에 대한 비율(0~1)이고 왼쪽 위가 원점이다. 요청한 seq 중 없는 것은 lines에서 빠진다.
export type EvidenceLines = {
  evidenceFileId: number; mimeType: string;
  lines: { seq: number; page: number; bbox: { x: number; y: number; w: number; h: number }; text: string }[];
};

export function getEvidenceLines(incidentId: string, evidenceVersionId: number, seqs: number[], signal: AbortSignal) {
  const query = new URLSearchParams(seqs.map((seq) => ["seq", String(seq)]));
  return employeeRequest<EvidenceLines>(
    `employee/incidents/${encodeURIComponent(incidentId)}/evidence-versions/${evidenceVersionId}/lines?${query}`, { signal });
}

// PDF 서류의 마스킹 사본 한 쪽(1부터)을 그린 PNG. downloadEvidence처럼 토큰이 필요해 blob으로 받는다.
export async function downloadEvidencePage(incidentId: string, evidenceVersionId: number, page: number, signal: AbortSignal) {
  const response = await employeeFetch(
    `employee/incidents/${encodeURIComponent(incidentId)}/evidence-versions/${evidenceVersionId}/pages/${page}`, { signal });
  return response.blob();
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

// 백엔드 AnalysisRows가 finding과 타임라인 evidenceData에 공통으로 넣는 근거 검증 결과
// 담당자가 입력한 근거는 인용문이 없고(quote null), 서류 버전과 줄 번호(seq)가 없는 근거도 있을 수 있다.
export type EvidenceCheck = {
  status: string; evidence: { quote: string | null; verified: boolean; evidenceVersionId: number | null; seq: number | null }[];
  unknownLabels: string[]; unverifiedAmounts: string[];
};
export type Finding = EvidenceCheck & { displayText: string };
export type IncidentAnalysis = {
  jobs: { jobId: number; jobType: string; evidenceVersionId: number | null; jobStatus: string; failureReason: string | null }[];
  versions: { analysisVersionId: number; versionNo: number; jobType: string; createdAt: string }[];
  summary: { analysisVersionId: number; data: { sentences: Finding[]; checks: Finding[] } } | null;
  events: {
    id: number; occurredAt: string | null; timePrecision: string | null; description: string;
    excluded: boolean; sourceType: string;
    // 담당자가 고치거나 추가한 행(EMPLOYEE)은 evidence만 있어서 나머지 필드가 없을 수 있다.
    evidenceData: Partial<EvidenceCheck> | null;
  }[];
  discrepancies: {
    discrepancyId: string; aiValue: string; aiStatus: string; reviewStatus: string; confirmedValue: string | null; reason: string | null;
  }[];
  // 승인 대기 중인 변경안. changeId가 곧 분석 버전 id라 versionId로 내용을 읽는다.
  changes: { changeId: number; jobType: string; jobId: number; beforeAnalysisVersionId: number | null; createdAt: string }[];
  // 서버가 occurredAt 오름차순으로 준다. 모양의 주인은 백엔드 IncidentAnalysisResponse.BankEvent.
  bankSecurityEvents: BankSecurityEvent[];
  // 사건 분류. 결과가 없으면 null이고, outdated는 최근 분류 작업이 실패해 이전 결과를 보인다는 뜻이다. 모양의 주인은 백엔드 IncidentAnalysisResponse.FraudClassification.
  fraudType: {
    value: string; label: string; reason: string; finding: Finding; methods: { code: string; label: string }[]; outdated: boolean;
  } | null;
};
// eventData는 eventType마다 모양이 다르고 값이 빠질 수 있어, 쓰는 쪽에서 없는 값은 건너뛴다.
export type BankSecurityEvent = {
  id: number; eventType: string; occurredAt: string; transactionId: number | null;
  eventData: {
    ip?: string; deviceId?: string; newDevice?: boolean; remoteApp?: boolean; // LOGIN, DEVICE
    kind?: string; message?: string; // WARNING
    warningEventId?: number; answer?: string; // NORMAL, CANCEL // RESPONSE
  } | null;
};

export function getIncidentAnalysis(incidentId: string, signal: AbortSignal, versionId?: number) {
  const query = versionId === undefined ? "" : `?versionId=${versionId}`;
  return employeeRequest<IncidentAnalysis>(`employee/incidents/${encodeURIComponent(incidentId)}/analysis${query}`, { signal });
}

export type AiJobStatus = {
  jobId: number; jobType: string; jobStatus: "QUEUED" | "RUNNING" | "DONE" | "FAILED";
  result: { analysisVersionId: number } | null; failureReason: string | null;
};

// version은 사건 version이다. CASE 범위는 evidenceVersionIds를 보내지 않는다.
export function createAiJob(incidentId: string, idempotencyKey: string, body: {
  jobType: "TIMELINE" | "SUMMARY"; scope: "CASE" | "EVIDENCE"; evidenceVersionIds?: number[]; instruction?: string; version: number;
}) {
  return employeeRequest<{ jobId: number; jobType: string; jobStatus: string }>(
    `employee/incidents/${encodeURIComponent(incidentId)}/jobs`, {
      method: "POST",
      headers: { "Content-Type": "application/json", "Idempotency-Key": idempotencyKey },
      body: JSON.stringify(body),
    });
}

export function getAiJob(jobId: number, signal: AbortSignal) {
  return employeeRequest<AiJobStatus>(`employee/jobs/${jobId}`, { signal, cache: "no-store" });
}

// 비슷한 사례 조회와 AI 고르기 요청. 모양의 주인은 백엔드 SimilarCasesResponse이다. 고른 사례의 reason과 differences는 저장된 SIMILAR 결과의 finding JSON(AnalysisRows.similarData)이고 결정은 응답 때 DB에서 읽은 값이다.
export type SimilarTag = { code: string; name: string };
export type SimilarFraud = { code: string; name: string } | null;
export type SimilarDecision = {
  kind: "APPROVED" | "REJECTED"; rate: number | null; amount: number | null; rejectKind: "EXCLUDED" | "GROSS_NEGLIGENCE" | null;
};
type SimilarCodeScore = { score: number; common: SimilarTag[]; onlyCurrent: SimilarTag[]; onlyOther: SimilarTag[] };
export type SimilarCase = {
  caseNo: number; incidentId: number; incidentNumber: string; score: number; decision: SimilarDecision;
  items: SimilarCodeScore; tag: SimilarCodeScore;
  fraud: { score: number; current: SimilarFraud; other: SimilarFraud };
  damage: { score: number; current: number; other: number };
};
export type SimilarPick = {
  caseNo: number; incidentId: number; incidentNumber: string; contrast: boolean; decision: SimilarDecision;
  reason: Finding; differences: Finding[];
};
export type SimilarCases = {
  status: "READY" | "NO_TAGGING";
  current: { incidentNumber: string; tags: SimilarTag[]; items: SimilarTag[]; fraudType: SimilarFraud; damageAmount: number } | null;
  cases: SimilarCase[];
  explanation: {
    jobId: number; status: AiJobStatus["jobStatus"]; failureReason: string | null; outdated: boolean;
    result: { analysisVersionId: number; picks: SimilarPick[] } | null;
  } | null;
  explainBlockedReason: string | null;
  usesSuggestion: boolean;
};

// 화면에 참고로 보이는 유사 사례의 최소 유사도(판정 40 + 태그 30 + 수법 20 + 피해액 10, 100점 만점).
// 덜 비슷한 사례가 섞이면 참고값이 흐려져서 유사사례 화면과 자율배상 참고 칸이 같이 이 기준을 쓴다. 서버 후보 추리기와는 별개다.
export const similarMinScore = 50;

// 고르기 결과의 caseNo는 고를 당시 순위라 재분석 후 다른 사건을 가리킬 수 있어, 지금 후보의 점수는 incidentId로 찾는다.
// 지금 후보에 없는 사건이면 undefined다.
export const currentScoreOf = (cases: SimilarCase[], incidentId: number) => cases.find((item) => item.incidentId === incidentId)?.score;

export function getSimilarCases(incidentId: string, signal: AbortSignal) {
  return employeeRequest<SimilarCases>(`employee/incidents/${encodeURIComponent(incidentId)}/similar-cases`, { signal, cache: "no-store" });
}

export type ViewGrant = { grantId: number; requestedAt: string; approvedAt: string; viewUntil: string };

// 다른 직원 담당 사건의 열람 권한 요청. 서버가 모의 관리자 승인으로 요청 몇 초 뒤를 승인 시각으로 정한다.
export function requestViewGrant(incidentId: string, body: { scope: string[]; viewUntil: string; reason: string }) {
  return employeeRequest<ViewGrant>(`employee/incidents/${encodeURIComponent(incidentId)}/view-grants`, {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body),
  });
}

export function requestSimilarExplanation(incidentId: string) {
  return employeeRequest<{ jobId: number }>(`employee/incidents/${encodeURIComponent(incidentId)}/similar-cases/explanations`, { method: "POST" });
}

// 서류 종류 이름표. 주인은 백엔드 domain.evidence.DocumentType(label())이고 응답에 이름이 없어 사본을 둔다. 바꾸면 같이 고친다.
const documentTypeLabels = {
  PRIVACY_CONSENT: "개인정보 수집 동의서", ID_CARD: "신분증", INCIDENT_CONFIRMATION: "사건사고사실확인원", TRANSFER_HISTORY: "이체 내역 캡처",
  RELIEF_APPLICATION: "피해구제신청서", PHOTO: "사진", CALL_RECORDING: "통화 녹음", TRANSCRIPT: "대화 기록", EVIDENCE: "기타 증빙",
} as const;
export const documentTypes = Object.keys(documentTypeLabels) as (keyof typeof documentTypeLabels)[];
// 표에 없는 코드는 빠진 것이 화면에서 드러나도록 코드 그대로 보인다.
export function documentTypeLabel(code: string): string {
  return (documentTypeLabels as Record<string, string>)[code] ?? code;
}

// 작업 종류 이름표. 주인은 백엔드 domain.ai.JobType이고 응답에 이름이 없어 사본을 둔다. 바꾸면 같이 고친다.
const jobTypeLabels: Record<string, string> = {
  READ: "서류 읽기", TIMELINE: "타임라인", SUMMARY: "사건 요약", DOC_CHECK: "서류 점검", TAGGING: "자율배상 점검 태깅",
  CLASSIFY: "서류 분류", PRECHECK: "업로드 사전 점검", SIMILAR: "유사 사례 비교", FRAUD_TYPE: "사건 분류",
};
export function jobTypeLabel(code: string): string {
  return jobTypeLabels[code] ?? code;
}

// 근거(evidence)는 보내지 않는다. 백엔드에서 선택 입력이고, 서류 줄 목록 API가 아직 없어 화면에서 고를 수 없다.
export type TimelineEventInput = { occurredAt?: string; timePrecision: "MINUTE" | "DAY" | "TIME" | "UNKNOWN"; description: string };
export type ReviewActionBody = { reason?: string; version: number } & (
  | { reviewType: "AI_CHANGE"; action: "APPROVE" | "DISMISS"; payload: { changeId: number } }
  | { reviewType: "TIMELINE"; action: "ADD"; payload: { event: TimelineEventInput } }
  | { reviewType: "TIMELINE"; action: "UPDATE"; payload: { eventId: number; event: TimelineEventInput } }
  | { reviewType: "TIMELINE"; action: "EXCLUDE"; payload: { eventId: number } }
  | { reviewType: "CLASSIFICATION"; action: "UPDATE"; payload: { evidenceFileId: number; documentType: string } }
  | { reviewType: "DISCREPANCY"; action: "RESOLVE"; payload: { discrepancyId: string; confirmedValue: string } }
);

export function saveReviewAction(incidentId: string, body: ReviewActionBody) {
  return employeeRequest<{ reviewType: string; targetId: string; reviewStatus: string; version: number }>(
    `employee/incidents/${encodeURIComponent(incidentId)}/review-actions`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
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
  return employeeRequest(`employee/incidents/${encodeURIComponent(incidentId)}/assign`, {
    method: "POST",
    headers: { "Idempotency-Key": crypto.randomUUID() },
  });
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
    clearEmployeeSession();
  }
}

export type RefundDecisionType = "SUBMIT_TO_FSS" | "REJECT";
export type DecisionType = RefundDecisionType | "APPROVE";
export type DecisionResponse = {
  decisionId: number; applicationStatus: string; compensationAmount: number | null; depositTransactionId: number | null;
  incidentStatus: string; version: number;
};

export type ApplicationProgressResponse = {
  applicationStatus: string; incidentStatus: string; depositTransactionId: number | null; version: number;
};

function advanceApplication(path: string, version: number) {
  return employeeRequest<ApplicationProgressResponse>(path, {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ version }),
  });
}

export function completeRefund(incidentId: string, version: number) {
  return advanceApplication(`employee/incidents/${encodeURIComponent(incidentId)}/refund-results/complete`, version);
}

// 금감원 환급 결정(FSS_DECIDED)을 받은 뒤 영업점에 환급금 지급을 통지한다. 지급 완료 결과는 서버(현재 모의 응답)가 보낸다.
export function notifyRefundBranch(incidentId: string, version: number) {
  return advanceApplication(`employee/incidents/${encodeURIComponent(incidentId)}/refund/branch-notice`, version);
}

// 자율배상도 환급과 같다: 영업점 지급 통지(queue) → 지급 완료 수신(서버 모의 응답, 이때 입금) → 절차 종료(complete).
export function queueCompensationPayout(applicationId: number, version: number) {
  return advanceApplication(`employee/applications/${applicationId}/payout/queue`, version);
}

export function completeCompensationPayout(applicationId: number, version: number) {
  return advanceApplication(`employee/applications/${applicationId}/payout/complete`, version);
}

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

export function createNote(incidentId: string, content: string) {
  return employeeRequest<{ noteId: number; createdAt: string }>(
    `employee/incidents/${encodeURIComponent(incidentId)}/notes`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ content }),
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
export type CheckItemReference = Finding & { text: string };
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
  // 사유는 서버에서 선택값이다. 사건 화면은 배상액 계산 때 판단만 함께 저장한다.
  items: { itemCode: string; incidentTransactionId: number | null; employeeResult: CheckStatus; reason?: string }[];
  complete: boolean; reason?: string; version: number;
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
