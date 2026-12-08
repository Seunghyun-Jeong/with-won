import { applicationProcedures, type Procedure } from '@/application'
import type { ApiEvidence, ApiFormVersion, ApiIncident, ApiIncidentDetail, ApiSupplement, ReliefForm } from '@/customerApi'
import { applicationTypes } from '@/customerApplication'
import { evidenceDocumentNames } from '../application/submissionDocuments'
import { caseTimestamp, type ReliefCase } from './caseHistory'

const statuses: Record<string, string> = {
  DRAFT: '작성 중', RECEIVED: '접수 완료', SUBMITTED: '접수 완료',
  IN_REVIEW: '심사 중', REVIEW: '심사 중', AWAITING_SUPPLEMENT: '보완 대기',
  SUPPLEMENT_REQUIRED: '보완 대기', SUPPLEMENT_PENDING: '보완 대기', FSS_SUBMITTED: '금감원 제출',
  REJECTED: '반려', WITHDRAWN: '철회', COMPLETED: '처리 완료', CLOSED: '신청 종료',
  REQUESTED: '검토 대기', SENT: '보완 요청', RESPONDED: '보완 제출 완료', APPROVED: '승인', PENDING: '처리 대기',
}
const evidenceNames: Record<string, string> = {
  ...evidenceDocumentNames,
  PRIVACY_CONSENT: '개인정보 수집 동의서', TRANSFER_HISTORY: '이체 내역', EVIDENCE: '추가 증빙',
  PHOTO: '문자·메신저 캡처', CALL_RECORDING: '통화 녹음', TRANSCRIPT: '대화 기록',
}

export const statusLabel = (status: string) => statuses[status] ?? '처리 중'

const procedureLabels: Record<string, string> = {
  ...statuses, REFUND_CONFIRMED: '환급금 확정', BRANCH_PAID: '지급 확인 중', REFUNDED: '환급 완료',
  APPROVED: '배상 승인', PAYOUT_PENDING: '배상 대기', COMPLETED: '배상 완료',
}
const endedStatuses = new Set(['REFUNDED', 'COMPLETED', 'REJECTED', 'WITHDRAWN'])
const branchingStatuses = ['AWAITING_SUPPLEMENT', 'REJECTED', 'WITHDRAWN']
export const customerProcedureNames = { refund: '환급 신청', compensation: '자율배상 신청' } as const
export const customerProcedureSteps: Record<Procedure, readonly string[]> = {
  refund: ['REVIEW', 'FSS_SUBMITTED', 'REFUND_CONFIRMED', 'REFUNDED'],
  compensation: ['REVIEW', 'APPROVED', 'PAYOUT_PENDING', 'COMPLETED'],
}
// 진행 막대에 따로 칸이 없는 상태는 가까운 단계 위치에 표시한다.
// BRANCH_PAID: 영업점 지급 결과를 받았고 담당자가 확인하면 REFUNDED 로 끝난다 (백엔드 V10 이후 환급 흐름)
const customerStepPositions: Record<string, string> = {
  AWAITING_SUPPLEMENT: 'REVIEW',
  BRANCH_PAID: 'REFUND_CONFIRMED',
}
export const customerStepPosition = (status: string) => customerStepPositions[status] ?? status

export const procedureStatusLabel = (status: string) => procedureLabels[status] ?? '처리 중'
const isEndedProcedure = (status: string) => endedStatuses.has(status)
export const isAwaitingEmployeeReview = (incidentStatus: string) => incidentStatus === 'RECEIVED' || incidentStatus === 'SUBMITTED'

function readProcedureStatuses(incidentStatus: string, values?: ApiIncident['applicationStatuses']): ReliefCase['procedureStatuses'] {
  if (!values) return undefined
  return Object.fromEntries(applicationProcedures.flatMap((procedure) => {
    const status = values[applicationTypes[procedure]]
    if (!status || status === 'DRAFT') return []
    if (['REVIEW', 'IN_REVIEW', 'SUBMITTED', 'RECEIVED'].includes(status)) {
      return [[procedure, isAwaitingEmployeeReview(incidentStatus) ? 'RECEIVED' : 'REVIEW']]
    }
    if (['SUPPLEMENT_REQUIRED', 'SUPPLEMENT_PENDING'].includes(status)) return [[procedure, 'AWAITING_SUPPLEMENT']]
    if (status === 'PAID') return [[procedure, procedure === 'refund' ? 'REFUNDED' : 'COMPLETED']]
    return [[procedure, customerProcedureSteps[procedure].includes(customerStepPosition(status)) || branchingStatuses.includes(status) ? status : 'UNKNOWN']]
  }))
}

function incidentStatusLabel(status: string, procedureStatuses?: ReliefCase['procedureStatuses']) {
  const active = Object.values(procedureStatuses ?? {})
  if (!active.length) return statusLabel(status)
  if (active.every((value) => value === active[0])) return procedureStatusLabel(active[0])
  if (active.includes('AWAITING_SUPPLEMENT')) return '보완 대기'
  if (active.every(isEndedProcedure)) {
    return active.some((value) => value === 'REJECTED' || value === 'WITHDRAWN') ? '신청 종료' : '처리 완료'
  }
  return '진행 중'
}

export function evidenceTitle(file: Pick<ApiEvidence, 'documentType' | 'originalName'>) {
  if (/^책임분담신청서(?:와문진표)?-/.test(file.originalName ?? '')) return '비대면 금융사고 책임분담 신청서'
  return evidenceNames[file.documentType] ?? '제출 자료'
}

export function formInfo(version: ApiFormVersion): ReliefForm | undefined {
  try { return JSON.parse(version.formData) as ReliefForm } catch { return undefined }
}

export function supplementTargets(request: ApiSupplement): Procedure[] {
  return applicationProcedures.filter((procedure) =>
    procedure === 'refund' ? request.refundTarget : request.compensationTarget)
}

export function historyRecord(incident: ApiIncident): ReliefCase {
  const procedureStatuses = readProcedureStatuses(incident.incidentStatus, incident.applicationStatuses)
  return {
    id: incident.incidentNumber,
    submittedAt: caseTimestamp(incident.submittedAt),
    refund: 'review',
    compensation: 'review',
    statusText: incidentStatusLabel(incident.incidentStatus, procedureStatuses),
    procedureStatuses,
  }
}

export function caseProgress(detail: ApiIncidentDetail, request?: ApiSupplement): ReliefCase {
  const record = historyRecord({ ...detail, applicationStatuses: {
    ...Object.fromEntries(detail.applications.map(({ applicationType, status }) => [applicationType, status])),
    ...detail.applicationStatuses,
  } })
  const procedures = applicationProcedures.filter((procedure) => record.procedureStatuses?.[procedure])
  const offer = detail.incidentStatus !== 'CLOSED'
    ? applicationProcedures.find((procedure) => !detail.applications.some(({ applicationType }) =>
        applicationType === applicationTypes[procedure]))
    : undefined
  const targets = request ? supplementTargets(request) : []
  const awaitingSupplementReview = request?.status === 'RESPONDED' && targets.some((procedure) =>
    record.procedureStatuses?.[procedure] === 'REVIEW' || record.procedureStatuses?.[procedure] === 'AWAITING_SUPPLEMENT')
  return {
    ...record,
    request: request?.status === 'SENT' ? 'requested'
      : awaitingSupplementReview ? 'review' : undefined,
    supplementRequest: request ? {
      id: String(request.supplementRequestId),
      title: request.requiredItems,
      dueAt: request.dueAt,
      targets,
    } : undefined,
    offer,
    procedures,
  }
}