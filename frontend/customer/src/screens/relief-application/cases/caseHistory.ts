import { applicationProcedures, recentSubmissions, type Procedure, type Submission } from '@/application'
import { documentNames, type Attachment } from '../application/submissionDocuments'
import { compensationDateIssue, compensationStartDate, validApplicationDate } from '../application/applicationDates'

export type RefundStage = 'review' | 'submitted' | 'processing' | 'appeal' | 'decided' | 'paid' | 'ended'
export type CompensationStage =
  | 'review'
  | 'verified'
  | 'examining'
  | 'waiting'
  | 'calculating'
  | 'approved'
  | 'paid'
  | 'declined'
  | 'returned'
  | 'ended'
export type RequestStage = 'requested' | 'repeat' | 'review' | 'expiry-review' | 'ended'

export type CaseEvidence = { title: string; name: string; size?: number; attachment?: Attachment }
export type AdditionalAnswers = {
  occurrenceDate?: string
  incident: string
  story: string
  directTransfer: 'yes' | 'no' | ''
}
export type AdditionalSubmission = AdditionalAnswers & { applicantName?: string; procedure: Procedure; submittedAt: string }
export type SupplementSubmission = { file: CaseEvidence; note: string; submittedAt: string; requestId?: string }

export function additionalApplicationReady(procedure: Procedure, answers: AdditionalAnswers) {
  if (!validApplicationDate(answers.incident) || !answers.story.trim()) return false
  if (procedure === 'refund') return true
  const occurrence = answers.occurrenceDate ?? ''
  return Boolean(answers.directTransfer)
    && validApplicationDate(occurrence, compensationStartDate)
    && !compensationDateIssue(occurrence, answers.incident)
}

export type CaseActivity = {
  supplement?: SupplementSubmission
  previousSupplements?: SupplementSubmission[]
  additional?: AdditionalSubmission
  draft?: AdditionalAnswers
}

export type CaseProgress = {
  refund: RefundStage
  compensation: CompensationStage
  reviewStarted?: boolean
  request?: RequestStage
  supplementRequest?: { id: string; title: string; dueAt?: string | null; targets?: Procedure[] }
}

export type ReliefCase = CaseProgress & {
  id: string
  submittedAt: string | null
  example?: string
  offer?: Procedure
  summary?: Submission['summary']
  form?: Submission['form']
  submission?: Submission
  statusText?: string
  procedures?: Procedure[]
  procedureStatuses?: Partial<Record<Procedure, string>>
}

export const incidentDocument = '사건사고사실확인원'
export const requestDate = '2026.11.20'
export const requestDeadline = '2026.12.04'

const day = (date: string) => `${date}T05:20:00.000Z`
const exampleForm: NonNullable<Submission['form']> = {
  incident: '2026-11-18T14:40',
  story: '11월 18일 출금을 확인하고 피해 사실을 알게 됐어요.',
  directTransfer: 'no',
  evidence: [
    { title: incidentDocument, name: '사건사고사실확인원.pdf' },
    { title: documentNames.id, name: '신분증_사본.png' },
  ],
}
const exampleSummary = {
  procedures: [...applicationProcedures],
  transactionCount: 2,
  total: 2_000_000,
  documentCount: 2,
}

function example(id: string, label: string, fields: Partial<ReliefCase> = {}): ReliefCase {
  return {
    id: `WO-2026-${id}`,
    example: label,
    submittedAt: day('2026-11-25'),
    refund: 'review',
    compensation: 'review',
    summary: exampleSummary,
    form: exampleForm,
    ...fields,
  }
}

export const featuredExamples = [
  example('00128', '보완 요청', {
    refund: 'processing',
    compensation: 'examining',
    request: 'requested',
  }),
  example('00116', '환급 제출 · 배상 심사 준비', {
    submittedAt: day('2026-11-21'),
    refund: 'submitted',
    compensation: 'verified',
  }),
  example('00103', '처리 완료', {
    submittedAt: day('2026-11-22'),
    refund: 'paid',
    compensation: 'paid',
  }),
]

export const otherExamples = [
  example('00129', '접수 완료'),
  example('00130', '서류 확인 중', { reviewStarted: true }),
  example('00131', '두 절차 진행 중', { refund: 'appeal', compensation: 'waiting' }),
  example('00132', '보완 서류 확인 중', {
    refund: 'processing',
    compensation: 'examining',
    request: 'review',
  }),
  example('00133', '재보완 요청', { refund: 'processing', compensation: 'examining', request: 'repeat' }),
  example('00134', '종료 여부 확인 중', {
    refund: 'processing',
    compensation: 'examining',
    request: 'expiry-review',
  }),
  example('00135', '기한 경과로 종료', {
    refund: 'processing',
    compensation: 'ended',
    request: 'ended',
    offer: 'compensation',
  }),
  example('00136', '환급 진행 · 배상 심사', { refund: 'processing', compensation: 'examining' }),
  example('00137', '환급금 결정 통지', { refund: 'decided', compensation: 'calculating' }),
  example('00138', '배상 승인', { refund: 'paid', compensation: 'approved' }),
  example('00139', '배상 불승인', { refund: 'paid', compensation: 'declined' }),
  example('00140', '자율배상 신청 반려', {
    refund: 'processing',
    compensation: 'returned',
    offer: 'compensation',
  }),
]

export function getRecentCases(submissions: Submission[]): ReliefCase[] {
  return recentSubmissions(submissions).filter(({ submittedAt }) => Boolean(submittedAt)).map((item, index) => ({
    id: item.receiptNumber ?? `이전 신청 ${index + 1}`,
    submittedAt: item.submittedAt,
    submission: item,
    refund: 'review',
    compensation: 'review',
    ...item.progress,
    summary: item.summary,
    form: item.form,
  }))
}

export function hasSubmittedProcedure(item: ReliefCase, procedure: Procedure) {
  if (item.procedures) return item.procedures.includes(procedure)
  if (item.submission?.testPackages) return Boolean(item.submission.testPackages[procedure])
  return !item.submission?.summary || item.submission.summary.procedures.includes(procedure)
}

export function caseStatus(item: ReliefCase, activity?: CaseActivity): string {
  if (item.statusText) return item.statusText
  if (activity?.additional && item.offer === activity.additional.procedure) return '추가 신청 접수'
  if (canSubmitSupplement(item, activity)) return '보완 필요'
  if (activity?.supplement || item.request === 'review') return '보완 서류 확인 중'
  if (item.request === 'expiry-review') return '종료 여부 확인 중'
  if (item.request === 'ended') return '자율배상 신청 종료'
  if (item.compensation === 'returned') return '자율배상 신청 반려'
  if (item.refund === 'paid' && item.compensation === 'paid') return '처리 완료'
  if (item.compensation === 'declined') return '배상 불승인'
  if (item.compensation === 'approved') return '배상 결과 확정'
  if (item.refund === 'decided') return '환급금 확정'
  if (item.reviewStarted) return '서류 확인 중'
  if (item.refund !== 'review' || item.compensation !== 'review') return '진행 중'
  return '접수 완료'
}

export function canSubmitSupplement(item: ReliefCase, activity?: CaseActivity) {
  if (item.request !== 'requested' && item.request !== 'repeat') return false
  const id = item.supplementRequest?.id ?? item.request
  return ![...(activity?.previousSupplements ?? []), activity?.supplement].some((record) =>
    record && (record.requestId === id || (!record.requestId && !item.supplementRequest)),
  )
}

export function savedSupplement(
  item: ReliefCase,
  activity?: CaseActivity,
): SupplementSubmission | undefined {
  if (activity?.supplement) return activity.supplement
  if (!item.example || item.request !== 'review') return undefined
  return {
    file: { title: incidentDocument, name: '사건사고사실확인원_보완.pdf' },
    note: '',
    submittedAt: day('2026-11-27'),
  }
}

const caseActivityKey = 'withwon-case-activity-v1'

export function readCaseActivities(customerId: number): Record<string, CaseActivity> {
  try {
    const data: unknown = JSON.parse(localStorage.getItem(`${caseActivityKey}:${customerId}`) ?? '{}')
    if (data && typeof data === 'object' && !Array.isArray(data))
      return data as Record<string, CaseActivity>
  } catch {
    // An unreadable preview store can be replaced by the next save.
  }
  return {}
}

export function saveCaseActivity(customerId: number, caseId: string, patch: Partial<CaseActivity>) {
  const records = readCaseActivities(customerId)
  const current = records[caseId]
  if (
    (current?.additional && (patch.additional || patch.draft))
  ) {
    return records
  }
  const updated = { ...records, [caseId]: { ...current, ...patch } }
  localStorage.setItem(`${caseActivityKey}:${customerId}`, JSON.stringify(updated))
  return updated
}

export function saveCaseSupplement(customerId: number, item: ReliefCase, record: SupplementSubmission) {
  const current = readCaseActivities(customerId)[item.id]
  if (!canSubmitSupplement(item, current)) return undefined
  return saveCaseActivity(customerId, item.id, {
    previousSupplements: current?.supplement
      ? [...(current.previousSupplements ?? []), current.supplement]
      : current?.previousSupplements,
    supplement: { ...record, requestId: item.supplementRequest?.id ?? item.request },
  })
}

const dateFormatter = new Intl.DateTimeFormat('ko-KR', {
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  timeZone: 'Asia/Seoul',
})
const timeFormatter = new Intl.DateTimeFormat('ko-KR', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Asia/Seoul',
})

export function caseDate(value: string | null, includeTime = false): string {
  const date = new Date(caseTimestamp(value) ?? '')
  if (Number.isNaN(date.getTime())) return '날짜 미기록'
  return includeTime
    ? timeFormatter.format(date)
    : dateFormatter.format(date).replace(/\.\s*/g, '.').slice(0, 10)
}

export function caseTimestamp(value: string | null): string | null {
  return value && /^\d{4}-\d{2}-\d{2}T[\d:.]+$/.test(value) ? `${value}+09:00` : value
}
