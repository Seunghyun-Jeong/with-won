import axios from 'axios'
import type { CustomerContact } from './customerProfile'

export type ApplicationType = 'REFUND' | 'COMPENSATION'
export type ApiApplication = { applicationId: number; applicationType: string; status: string; version: number }
export type ApiIncident = {
  incidentId: number
  incidentNumber: string
  incidentStatus: string
  version: number
  createdAt: string
  submittedAt: string | null
  applicationStatuses?: Record<string, string>
}
export type ApiIncidentDraft = Pick<ApiIncident, 'incidentId' | 'version'> & { applications: ApiApplication[] }
export type ApiEvidence = {
  evidenceFileId: number
  evidenceVersionId?: number
  documentType: string
  originalName: string | null
  mimeType: string | null
  sizeBytes: number | null
}
export type EvidenceDocumentIssue = {
  documentType: string
  evidenceFileId: number | null
  fileName: string | null
  code: string
  message: string
}
export type ApiCheckItem = {
  itemCode: string
  question: string
  answerType: string
  answerOptions: string | string[] | null
  required: boolean
  scope: string
}
export type ConsentForm = { consentType: 'PRIVACY' | 'EXTERNAL_AI' | 'SUBMISSION'; consentVersion: string; content: string }
export type ApplicationConfig = { schemaVersion: string; checkItems: ApiCheckItem[]; consentForms: ConsentForm[] }
export type ApiAccount = { accountId: number; accountNumber: string; balance: number }
export type ApiTransaction = {
  transactionId: number
  amount: number
  transactedAt: string
  maskedRecipient: string | null
  selectable: boolean
  accountId: number
  counterpartyBank: string | null
}
export type ApiFormVersion = {
  formVersionId: number
  applicationId: number
  versionNo: number
  versionType: string
  formData: string
  schemaVersion: string
}
export type ApiSupplement = {
  supplementRequestId: number; refundTarget: boolean; compensationTarget: boolean
  message: string; requiredItems: string; status: string; dueAt: string | null; sentAt: string | null; createdAt: string | null
}
export type ApiIncidentDetail = ApiIncident & {
  applications: ApiApplication[]
  customerProfile: { name: string; phone: string | null }
  incidentDescription: string | null
  consents: { consentType: string; policyVersion: string }[]
  incidentTransactions: { transactionId: number; reviewStatus: string }[]
  applicationFormVersions: ApiFormVersion[]
  evidenceFiles: { evidenceFileId: number }[]
  confirmedFormVersionId: number | null
  supplementRequests: ApiSupplement[]
  amendmentRequests: { amendmentRequestId: number; requestType: string; status: string; reason: string }[]
  refundResults: { refundResultId: number; maskedAccountNumber: string; refundAmount: number; noticeDate: string }[]
}
export type ApiNotification = {
  notificationId: number; incidentId: number | null; title: string; message: string; read: boolean; createdAt: string
}
export type ApiOutcome = {
  applicationId: number; applicationType: string; status: string; message: string | null; amount: number | null
}
export type RefundAccountHistoryEntry = {
  sourceVersionId: number; financialInstitution: string; maskedAccountNumber: string
}
export type RefundAccountDetails = { financialInstitution: string; accountInfo: string; holderName: string }

export type ReliefForm = {
  applicant?: { name?: string; birthDate?: string; address?: string; phone?: string; email?: string; telephone?: string }
  victimAccountTransfers?: {
    financialInstitution: string; branch: string; assetType: string; accountInfo: string; holderName: string
    transferredAt?: string; amount?: number; virtualAssetTypeAndQuantity?: string
  }[]
  fraudAccountDeposits?: {
    financialInstitution: string; accountInfo: string; holderName: string; depositedAt?: string
    amount?: number; virtualAssetTypeAndQuantity?: string
  }[]
  refundAssetAccount?: RefundAccountDetails
  applicationReason?: string
  refundAccountNumber?: string
  compensationForm?: CompensationForm
}
export type EvidenceTransfer = { at: string; bank: string; account: string; holder: string; amount: number }
export type EvidenceApplication = {
  relief: {
    name: string; birth: string; mobile: string; email: string; address: string
    debitBank: string; debitAccount: string; branch: string
    refundBank: string; refundAccount: string; refundHolder: string
    narrative: string; transfers: EvidenceTransfer[]
  } | null
  police: { agency: string; reportDate: string; reportNumber: string; narrative: string } | null
  policeTransfers?: EvidenceTransfer[]
  recognizedAt: string
  compensationTransfers: EvidenceTransfer[]
  warnings: string[]
}
type CompensationForm = {
  firstRecognizedAt: string; incidentDescription: string; additionalNotes: string
  schemaVersion: string; questionnaire?: Record<string, string>
  unauthorizedTransferConfirmed?: boolean
  evidenceTransfers?: EvidenceTransfer[]
  occurrenceDate?: string
  policeReport?: Pick<NonNullable<EvidenceApplication['police']>, 'agency' | 'reportDate' | 'reportNumber'>
}
export type DraftRequest = {
  version: number
  applicationTypes?: ApplicationType[]
  incidentDescription: string
  reliefApplicationForm: ReliefForm
  transactionSelectionMode: 'LEDGER' | 'EVIDENCE_ONLY'
  transactionIds?: number[]
  compensationTransactionIds?: number[]
  customerDraft: object
  compensationForm?: CompensationForm
  refundAccountSourceVersionId?: number
  keepAsSavedDraft?: boolean
}
type Page<T> = { content: T[]; totalPages: number }
export type PrecheckField = { key: string; label: string; value: string | null; required: boolean; seq: number | null }
export type PrecheckConfirmation = {
  confirmedAt: string
  fields: { key: string; label: string; value: string; edited: boolean }[]
}
export type PrecheckEvidence = {
  evidenceFileId: number; evidenceVersionId: number; documentType: string; status: string; canProceed: boolean
  reasons: { code?: string; message: string }[]; notices: { code?: string; message: string }[]
  fields: PrecheckField[]; confirmation: PrecheckConfirmation | null
}
export type Precheck = { canProceed: boolean; evidences: PrecheckEvidence[] }

export function customerApi(accessToken: string, onExpired: () => void) {
  const http = axios.create({
    baseURL: '/api/v1/customer',
    headers: { Authorization: `Bearer ${accessToken}` },
    timeout: 20_000,
  })
  http.interceptors.response.use(undefined, (error: unknown) => {
    if (axios.isAxiosError(error) && error.response?.status === 401) onExpired()
    return Promise.reject(error)
  })
  const get = <T>(path: string, params?: object, signal?: AbortSignal) =>
    http.get<T>(path, { params, signal }).then(({ data }) => data)
  const write = <T>(method: 'POST' | 'PATCH' | 'DELETE', path: string, data?: unknown, key?: string, timeout?: number) =>
    http.request<T>({ method, url: path, data, timeout, headers: key ? { 'Idempotency-Key': key } : undefined })
      .then(({ data }) => data)
  const incident = (id: number) => `/incidents/${id}`
  async function allPages<T>(path: string, signal?: AbortSignal) {
    const content: T[] = []
    for (let page = 0; ; page++) {
      const result = await get<Page<T>>(path, { page, size: 100 }, signal)
      content.push(...result.content)
      if (page + 1 >= result.totalPages) return content
    }
  }

  return {
    config: (signal?: AbortSignal) => get<ApplicationConfig>('/application-config', undefined, signal),
    accounts: (signal?: AbortSignal) => get<ApiAccount[]>('/accounts', undefined, signal),
    profile: (signal?: AbortSignal) => get<CustomerContact>('/profile', undefined, signal),
    saveProfile: (contact: CustomerContact) => write<CustomerContact>('PATCH', '/profile', contact),
    incidents: (signal?: AbortSignal) => allPages<ApiIncident>('/incidents', signal),
    latestSavedDraft: (signal?: AbortSignal) =>
      get<ApiIncident | ''>('/incidents/drafts/latest', undefined, signal).then((draft) => draft || undefined),
    detail: (id: number, signal?: AbortSignal) => get<ApiIncidentDetail>(incident(id), undefined, signal),
    results: (id: number, signal?: AbortSignal) => get<ApiOutcome[]>(incident(id) + '/results', undefined, signal),
    // EventSource는 Authorization 헤더를 못 붙여 fetch 스트림으로 읽는다. 끊기면 3초 뒤 다시 연결하고, 놓친 변경이 있을 수 있어 재연결 때도 콜백을 부른다.
    progressStream: async (id: number, onChanged: () => void, signal: AbortSignal) => {
      for (let attempt = 0; !signal.aborted; attempt++) {
        try {
          const response = await fetch(`/api/v1/customer${incident(id)}/progress-stream`, {
            headers: { Authorization: `Bearer ${accessToken}`, Accept: 'text/event-stream' }, signal,
          })
          if (response.status === 401) return onExpired()
          if (response.status >= 400 && response.status < 500) return
          if (!response.ok || !response.body) throw new Error('진행 현황 스트림 연결 실패')
          if (attempt > 0) onChanged()
          const reader = response.body.pipeThrough(new TextDecoderStream()).getReader()
          for (let buffer = ''; ;) {
            const { done, value } = await reader.read()
            if (done) break
            const events = (buffer + value).split('\n\n')
            buffer = events.pop() ?? ''
            if (events.some((event) => /^event: ?changed$/m.test(event))) onChanged()
          }
        } catch { /* 끊김과 오류는 아래에서 다시 연결한다 */ }
        await new Promise((resolve) => {
          const timer = setTimeout(resolve, 3_000)
          signal.addEventListener('abort', () => { clearTimeout(timer); resolve(undefined) }, { once: true })
        })
      }
    },
    create: (applicationTypes: ApplicationType[], key: string) =>
      write<ApiIncidentDraft>('POST', '/incidents', { applicationTypes }, key),
    save: (id: number, data: DraftRequest) => write<ApiIncidentDraft>('PATCH', incident(id) + '/draft', data),
    addProcedure: (id: number, applicationType: ApplicationType, version: number) =>
      write<ApiIncidentDraft>('PATCH', incident(id) + '/draft', { applicationTypes: [applicationType], version }),
    refundAccountHistory: (signal?: AbortSignal) => get<RefundAccountHistoryEntry[]>('/refund-accounts/history', undefined, signal),
    deleteDraft: (id: number) => write<void>('DELETE', incident(id)).catch((error: unknown) => {
      if (!axios.isAxiosError(error) || error.response?.status !== 404) throw error
    }),
    consent: (id: number, forms: ConsentForm[]) => write<{ version: number }>('POST', incident(id) + '/consents', {
      consents: forms.map(({ consentType, consentVersion }) => ({ consentType, consentVersion, agreed: true })),
    }),
    transactions: (id: number, signal?: AbortSignal) => allPages<ApiTransaction>(incident(id) + '/available-transactions', signal),
    evidence: (id: number, signal?: AbortSignal) => get<ApiEvidence[]>(incident(id) + '/evidences', undefined, signal),
    upload: (id: number, file: Blob, filename: string, documentType: string, types: ApplicationType[],
      options?: { supplementRequestId?: number; purpose?: 'AMENDMENT' | 'ADDITIONAL_EVIDENCE' }) => {
      const form = new FormData()
      form.append('file', file, filename)
      form.append('documentType', documentType)
      form.append('refundTarget', String(types.includes('REFUND')))
      form.append('compensationTarget', String(types.includes('COMPENSATION')))
      if (options?.supplementRequestId) form.append('supplementRequestId', String(options.supplementRequestId))
      if (options?.purpose) form.append('purpose', options.purpose)
      return write<ApiEvidence>('POST', incident(id) + '/evidences', form, undefined, 120_000)
    },
    deleteEvidence: (id: number, evidenceId: number) => write<void>('DELETE', incident(id) + `/evidences/${evidenceId}`),
    download: (id: number, evidenceId: number, signal?: AbortSignal) => http
      .get<Blob>(incident(id) + `/evidences/${evidenceId}/content`, { responseType: 'blob', signal }).then(({ data }) => data),
    // 개인정보를 가린 사본만 받는다. 사본을 만들지 않는 형식은 원본이 오고 masked가 false다.
    maskedContent: (id: number, evidenceId: number, signal?: AbortSignal) => http
      .get<Blob>(incident(id) + `/evidences/${evidenceId}/masked-content`, { responseType: 'blob', signal })
      .then(({ data, headers }) => ({ blob: data, masked: headers['x-evidence-copy'] === 'MASKED' })),
    prechecks: (id: number, signal?: AbortSignal) => get<Precheck>(incident(id) + '/evidences/prechecks', undefined, signal),
    prepareFromEvidence: (id: number) =>
      write<EvidenceApplication>('POST', incident(id) + '/evidences/application-preview', undefined, undefined, 120_000),
    confirmEvidence: (id: number, evidenceFileId: number, evidenceVersionId: number, values: Record<string, string>) =>
      write<Precheck>('POST', incident(id) + `/evidences/${evidenceFileId}/confirmation`, { evidenceVersionId, values }),
    retryPrecheck: (id: number, evidenceFileId: number) =>
      write<Precheck>('POST', incident(id) + `/evidences/${evidenceFileId}/precheck/retry`),
    submit: (id: number, ids: number[], version: number, consentVersion: string, key: string) =>
      write<{ incidentNumber: string; submittedAt: string }>('POST', incident(id) + '/submit', {
        applicationIds: ids, version, submissionConsent: { consentVersion, agreed: true },
      }, key, 120_000),
    respond: (requestId: number, body: { version: number; message: string; evidenceVersionIds: number[];
      applicationUpdates: { applicationId: number; compensationForm: ReliefForm }[] }, key: string) =>
      write<void>('POST', `/supplement-requests/${requestId}/submissions`, body, key),
    amend: (id: number, body: { version: number; amendmentType: string; applicationIds: number[];
      reason: string; changes: object; evidenceVersionIds: number[] }, key: string) =>
      write<void>('POST', incident(id) + '/amendment-requests', body, key),
    notifications: (signal?: AbortSignal) => allPages<ApiNotification>('/notifications/page', signal),
    readNotification: (id: number) => write<void>('PATCH', `/notifications/${id}/read`),
    readAllNotifications: () => write<void>('PATCH', '/notifications/read-all'),
  }
}

export type CustomerApi = ReturnType<typeof customerApi>

export function evidenceDocumentIssues(error: unknown): EvidenceDocumentIssue[] {
  if (!axios.isAxiosError<{ code?: string; issues?: EvidenceDocumentIssue[] }>(error)) return []
  const response = error.response
  return response?.status === 422 && response.data?.code === 'INVALID_APPLICATION_DOCUMENTS' && Array.isArray(response.data.issues)
    ? response.data.issues : []
}

export type MaskedCopyReason = 'READING' | 'UNAVAILABLE'

// responseType이 blob이라 오류 본문도 Blob으로 오므로 텍스트로 읽어 JSON으로 푼다.
export async function maskedCopyReason(error: unknown): Promise<MaskedCopyReason | undefined> {
  if (!axios.isAxiosError(error) || error.response?.status !== 409 || !(error.response.data instanceof Blob)) return undefined
  try {
    const body = JSON.parse(await error.response.data.text()) as { code?: string; reason?: string }
    return body.code === 'MASKED_COPY_NOT_READY' && (body.reason === 'READING' || body.reason === 'UNAVAILABLE')
      ? body.reason : undefined
  } catch {
    return undefined
  }
}

export function customerApiCode(error: unknown) {
  return axios.isAxiosError<{ code?: string }>(error) ? error.response?.data?.code : undefined
}

export function customerApiMessage(error: unknown) {
  if (!axios.isAxiosError(error)) return error instanceof Error ? error.message : '다시 시도해 주세요.'
  switch (error.response?.status) {
    case 400: return '필수 정보와 첨부 서류를 확인해 주세요.'
    case 401: return '로그인이 만료됐어요. 다시 로그인해 주세요.'
    case 403: return '이 정보에 접근할 권한이 없어요.'
    case 404: return '신청 정보를 찾을 수 없어요.'
    case 409: return error.response.data?.code === 'ADDITIONAL_EVIDENCE_NOT_ALLOWED'
      ? '접수 후 진행 중인 신청에 추가 증빙을 첨부할 수 있어요. 신청 상세를 다시 열어 상태를 확인해 주세요.'
      : error.response.data?.code === 'PRECHECK_RETRY_NOT_ALLOWED' ? '지금은 재시도할 수 없어요. 직접 입력해 주세요.'
      : '신청 내용이 변경됐어요. 목록에서 다시 열어 최신 정보를 확인해 주세요.'
    case 413: return '서버에서 허용하는 파일 용량을 넘었어요.'
    case 422: return evidenceDocumentIssues(error).some(({ code }) => code === 'NOT_CONFIRMED')
      ? '서류에서 읽은 내용이 맞는지 확인하고 [확인]을 눌러 주세요.'
      : '첨부 서류의 종류와 내용을 확인해 주세요.'
    default: return '서버에 연결하지 못했어요. 잠시 후 다시 시도해 주세요.'
  }
}
