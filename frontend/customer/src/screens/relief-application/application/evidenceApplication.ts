import { selectedTransactions, steps, type Draft, type Procedure, type Transaction } from '@/application'
import type { ApiEvidence, ApplicationConfig, DraftRequest, EvidenceApplication, EvidenceTransfer, ReliefForm } from '@/customerApi'
import { awarenessDateLabel, awarenessTimeLabel } from './applicationDates'
import { documentNames, questionnaireAnswers, questionnaireNotes, questionnairePayload, questionnaireQuestions, questionnaireTransactionFields,
  type QuestionnaireAnswer, type QuestionnaireDetailKey, type QuestionnaireKey, type SnapshotSection, type TestPackage } from './submissionDocuments'

export const isGeneratedApplication = (name: string | null) => /^(피해구제신청서|책임분담신청서와문진표)-[0-9a-f]{16}\.pdf$/.test(name ?? '')
export const evidenceUploadStep = 6
export const evidenceDetailsStep = 7
export const evidenceQuestionnaireStep = 8
export const evidenceReviewStep = 9
export const evidenceRequiredDocuments = ['RELIEF_APPLICATION', 'INCIDENT_CONFIRMATION', 'ID_CARD'] as const
const evidenceStepNames: Record<number, string> = {
  [evidenceUploadStep]: '서류 첨부',
  [evidenceDetailsStep]: '피해 경위 확인',
  [evidenceQuestionnaireStep]: '비대면 금융사고 문진표',
  [evidenceReviewStep]: '서류 확인 및 제출',
}

export function evidenceProgress(procedures: readonly Procedure[], stage: number) {
  const skippedQuestions = procedures.includes('compensation') ? 0 : 1
  return {
    step: stage >= evidenceReviewStep ? stage - skippedQuestions : stage,
    totalSteps: evidenceReviewStep + 1 - skippedQuestions,
  }
}

export function evidenceResumeStep(draft: Pick<Draft, 'step' | 'procedures' | 'extractedApplication' | 'evidenceQuestionnaire'>) {
  if (!draft.extractedApplication) return Math.min(draft.step, evidenceUploadStep)
  if (draft.procedures.includes('compensation')) {
    if (draft.step > evidenceDetailsStep && draft.evidenceQuestionnaire?.unauthorizedTransferConfirmed !== true) return evidenceDetailsStep
    if (draft.step >= evidenceReviewStep && !evidenceQuestionnaireComplete(draft.evidenceQuestionnaire)) return evidenceQuestionnaireStep
  } else if (draft.step === evidenceQuestionnaireStep) return evidenceReviewStep
  return Math.min(draft.step, evidenceReviewStep)
}

export function evidenceSourceKey(files: ApiEvidence[]) {
  if (!evidenceRequiredDocuments.every((type) => files.some(({ documentType }) => documentType === type))) return undefined
  return files.filter(({ documentType }) => evidenceRequiredDocuments.some((type) => type === documentType))
    .map(({ evidenceFileId }) => evidenceFileId).sort((a, b) => a - b).join(',')
}

export function savedApplicationStep(draft: Pick<Draft, 'step' | 'procedures' | 'evidenceIntake' | 'extractedApplication' | 'evidenceQuestionnaire'>) {
  if (!draft.evidenceIntake) return steps[draft.step - 1] ?? steps[1]
  const stage = evidenceResumeStep(draft)
  const { step, totalSteps } = evidenceProgress(draft.procedures, stage)
  return `${String(step).padStart(2, '0')}/${totalSteps} · ${evidenceStepNames[stage] ?? steps[stage - 1]}`
}
type TransactionQuestion = typeof questionnaireTransactionFields[number]['key']
export type EvidenceQuestionnaire = Partial<Record<QuestionnaireKey, QuestionnaireAnswer>
  & Record<TransactionQuestion | QuestionnaireDetailKey, string> & { unauthorizedTransferConfirmed: boolean }>

export function evidenceQuestionnaireComplete(answers?: EvidenceQuestionnaire) {
  return Boolean(answers && questionnaireQuestions.every(({ key, options }) => options.some((option) => option === answers[key])))
}

const section = (title: string, rows: [string, string][]): SnapshotSection => ({
  title,
  items: rows.map(([label, value]) => ({ label, value })),
})

export const evidenceNarrative = (data: EvidenceApplication) => data.relief?.narrative || data.police?.narrative || ''

export function evidenceOccurrenceDate(data: EvidenceApplication) {
  return data.relief?.transfers.map(({ at }) => at.slice(0, 10)).filter(Boolean).sort()[0] ?? ''
}

const digits = (account: string) => account.normalize('NFKC').replace(/\D/g, '')
const bankKey = (bank: string) => bank === '금융회사 미확인' ? ''
  : bank.normalize('NFKC').replace(/\s/g, '').replace(/^[A-Za-z]+/, '').replace(/은행$/, '')
const ledgerTimestamp = (transaction: Transaction) => transaction.time ? transaction.date + 'T' + transaction.time : ''

function matchesPoliceTransfer(transaction: Transaction, transfer: EvidenceTransfer) {
  const recipient = digits(transaction.recipient.account)
  const bank = bankKey(transaction.recipient.bank)
  return transfer.amount === transaction.amount && recipient.length >= 4 && digits(transfer.account).endsWith(recipient)
    && Boolean(bank) && bank === bankKey(transfer.bank)
}

export function matchEvidenceTransactions(draft: Parameters<typeof selectedTransactions>[0] & Pick<Draft, 'extractedApplication'>) {
  const source = draft.extractedApplication
  const selected = selectedTransactions(draft)
  const relief = source?.relief
  const accountMatches = !relief?.debitAccount || digits(relief.debitAccount) === digits(draft.debitAccount)
  const sourceTransfers = accountMatches ? relief?.transfers ?? [] : []
  const policeTransfers = accountMatches ? source?.policeTransfers ?? [] : []
  const policeReportDate = source?.police?.reportDate
  const ledger = draft.remote?.transactions ?? selected
  const matches = (transaction: Transaction, transfer: EvidenceTransfer) => {
    if (transaction.amount !== transfer.amount) return false
    if (transfer.at && !transfer.at.startsWith(ledgerTimestamp(transaction) || transaction.date)) return false
    const visibleSuffix = transaction.recipient.account.match(/\d{3,}$/)?.[0]
    return !transfer.account || !visibleSuffix || digits(transfer.account).endsWith(visibleSuffix)
  }
  return selected.map((transaction) => {
    const candidates = sourceTransfers.filter((transfer) => matches(transaction, transfer))
    const candidate = candidates.length === 1 ? candidates[0] : undefined
    const direct = candidate && selected.filter((other) => matches(other, candidate)).length === 1 ? candidate : undefined
    const hasConflictingTime = sourceTransfers.some((item) => matchesPoliceTransfer(transaction, item) && !matches(transaction, item))
    // A police report may list the amount and recipient without a time. Require a unique ledger entry for that debit account.
    const supported = !direct && candidates.length === 0 && !hasConflictingTime && ledgerTimestamp(transaction)
      ? policeTransfers.filter((transfer) => matchesPoliceTransfer(transaction, transfer) &&
        ledger.filter((entry) => entry.account === transaction.account && (!policeReportDate || entry.date <= policeReportDate)
          && matchesPoliceTransfer(entry, transfer)).length === 1 && (!policeReportDate || transaction.date <= policeReportDate))
      : []
    const sourceTransfer = direct ?? (supported.length === 1 ? supported[0] : undefined)
    const transfer: EvidenceTransfer = {
      at: ledgerTimestamp(transaction) || sourceTransfer?.at || '',
      bank: sourceTransfer?.bank || transaction.recipient.bank,
      account: sourceTransfer?.account || transaction.recipient.account,
      holder: sourceTransfer?.holder ?? '',
      amount: transaction.amount,
    }
    return { transaction, transfer,
      compensation: Boolean(sourceTransfer && source?.compensationTransfers.some((item) =>
        item.at === sourceTransfer.at && item.amount === sourceTransfer.amount && item.account === sourceTransfer.account)) }
  })
}

export function evidenceCompensationRows(rows: ReturnType<typeof matchEvidenceTransactions>) {
  const identified = rows.filter(({ compensation }) => compensation)
  // If OCR could not identify a subset, the customer confirms the displayed ledger transactions in step 7.
  return identified.length ? identified : rows
}

export function evidenceRefundAccount(draft: Draft) {
  const relief = draft.extractedApplication?.relief
  if (!relief) return undefined
  if (relief.refundAccount) return { financialInstitution: relief.refundBank, accountInfo: relief.refundAccount, holderName: relief.refundHolder }
  if (draft.refundAccount && draft.refundAccount === draft.debitAccount) {
    return { financialInstitution: '우리은행', accountInfo: draft.debitAccount, holderName: relief.name }
  }
  return undefined
}

type EvidencePacketData = {
  applicant: { name: string; birth: string; mobile: string; email: string; debitAccount: string }
  police?: NonNullable<ReliefForm['compensationForm']>['policeReport']
  recognizedAt: string
  occurrenceDate: string
  narrative: string
  compensationTransfers: EvidenceTransfer[]
}

export function evidencePacket(data: EvidencePacketData, questionnaire: EvidenceQuestionnaire, consents: string[], signedAt: string): TestPackage {
  const { applicant, police, recognizedAt, narrative, compensationTransfers } = data
  const occurrenceDate = data.occurrenceDate || compensationTransfers.map(({ at }) => at.slice(0, 10)).filter(Boolean).sort()[0] || ''
  const total = compensationTransfers.reduce((sum, transfer) => sum + transfer.amount, 0)
  return {
    attachments: [],
    supplements: {},
    unauthorizedTransferConfirmed: questionnaire.unauthorizedTransferConfirmed === true,
    signature: { name: applicant.name, signedAt, consents },
    submittedAt: signedAt,
    forms: [
      { title: documentNames.compensation, sections: [
        section('신청인', [
          ['성명', applicant.name], ['생년월일', applicant.birth], ['휴대전화번호', applicant.mobile], ['전자우편주소', applicant.email],
        ]),
        section('피해 거래', [
          ['출금 계좌번호 또는 계정정보', applicant.debitAccount],
          ['이체 피해액 합계', String(total)], ['사고 발생일', occurrenceDate],
          [awarenessDateLabel, recognizedAt.slice(0, 10)], [awarenessTimeLabel, recognizedAt.slice(11, 16)],
        ]),
        ...compensationTransfers.map((transfer, index) => section(`피해 거래 ${index + 1}`, [
          ['송금·이체·이전일시', transfer.at.replace('T', ' ')], ['받는 금융회사등', transfer.bank],
          ['받는 계좌번호 또는 계정정보', transfer.account], ['받는 계좌 명의인', transfer.holder],
          ['송금·이체·이전 금액 (원)', String(transfer.amount)],
        ])),
        section('신고 및 피해구제 접수', [
          ['수사기관', police?.agency ?? ''], ['수사기관 신고일', police?.reportDate ?? ''],
          ['경찰 사건번호', police?.reportNumber ?? ''],
        ]),
        section('사고 경위', [['피해 경위 및 신청사유', narrative]]),
      ] },
      { title: documentNames.questionnaire, sections: [
        section('거래 확인 내역', [
          ['성명', applicant.name], ['거래를 확인한 일시', recognizedAt.replace('T', ' ')],
          ...questionnaireTransactionFields.map(({ key, label }): [string, string] => [label, questionnaire[key] ?? '']),
        ]),
        section('사고 관련 확인 사항', [
          ...questionnaireQuestions.flatMap(({ key, label, other }): [string, string][] => {
            const answer = questionnaire[key]
            const row: [string, string] = [label, answer ? questionnaireAnswers[answer] : '']
            return answer === 'OTHER' && other ? [row, [other.label, questionnaire[other.key] ?? '']] : [row]
          }),
          [questionnaireNotes.label, questionnaire[questionnaireNotes.key] ?? ''],
        ]),
      ] },
    ],
  }
}

export function submittedEvidencePacket(form: ReliefForm | undefined, submittedAt: string | null) {
  const details = form?.compensationForm
  if (!form || !submittedAt || !details?.unauthorizedTransferConfirmed || !details.evidenceTransfers?.length) return
  const { name = '', birthDate = '', phone = '', email = '' } = form.applicant ?? {}
  return evidencePacket({
    applicant: { name, birth: birthDate, mobile: phone, email, debitAccount: form.victimAccountTransfers?.[0]?.accountInfo ?? '' },
    police: details.policeReport,
    recognizedAt: details.firstRecognizedAt ?? '',
    occurrenceDate: details.occurrenceDate ?? '',
    narrative: details.incidentDescription ?? '',
    compensationTransfers: details.evidenceTransfers,
  }, { ...details.questionnaire, unauthorizedTransferConfirmed: true }, [], submittedAt)
}

export function evidenceDraftRequest(draft: Draft, config: ApplicationConfig): DraftRequest {
  if (!draft.remote) throw new Error('서버 신청 정보를 다시 열어 주세요.')
  const { remote, ...customerDraft } = draft
  const data = draft.extractedApplication
  const relief = data?.relief
  const narrative = data ? evidenceNarrative(data) : ''
  const includesCompensation = draft.procedures.includes('compensation')
  const rows = matchEvidenceTransactions(draft)
  const compensation = includesCompensation ? evidenceCompensationRows(rows) : []
  const scoped = !draft.procedures.includes('refund') && compensation.length ? compensation : rows
  const refund = evidenceRefundAccount(draft)
  const questionnaire = draft.evidenceQuestionnaire
  const police = data?.police
  const form: ReliefForm = relief ? {
    applicant: { name: relief.name, birthDate: relief.birth, address: relief.address, phone: relief.mobile, email: relief.email },
    victimAccountTransfers: scoped.map(({ transaction, transfer }) => ({
      financialInstitution: relief.debitBank || '우리은행', branch: relief.branch, assetType: '원화',
      accountInfo: transaction.account, holderName: relief.name, transferredAt: transfer.at || undefined, amount: transfer.amount,
    })),
    fraudAccountDeposits: scoped.map(({ transfer }) => ({
      financialInstitution: transfer.bank, accountInfo: transfer.account, holderName: transfer.holder, amount: transfer.amount,
    })),
    refundAssetAccount: refund,
    applicationReason: narrative,
    refundAccountNumber: refund?.accountInfo,
  } : {}
  return {
    version: remote.version,
    transactionSelectionMode: 'LEDGER',
    transactionIds: scoped.flatMap(({ transaction }) => transaction.id ?? []),
    compensationTransactionIds: includesCompensation && data && relief ? compensation.flatMap(({ transaction }) => transaction.id ?? []) : undefined,
    incidentDescription: narrative,
    reliefApplicationForm: form,
    customerDraft: { ...customerDraft, step: evidenceResumeStep(draft) },
    compensationForm: includesCompensation && data && relief ? {
      firstRecognizedAt: data.recognizedAt,
      incidentDescription: narrative,
      additionalNotes: '',
      schemaVersion: config.schemaVersion,
      questionnaire: questionnairePayload((key) => questionnaire?.[key], (key) => questionnaire?.[key]),
      unauthorizedTransferConfirmed: questionnaire?.unauthorizedTransferConfirmed === true,
      evidenceTransfers: compensation.map(({ transfer }) => transfer),
      occurrenceDate: evidenceOccurrenceDate(data),
      policeReport: police ? { agency: police.agency, reportDate: police.reportDate, reportNumber: police.reportNumber } : undefined,
    } : undefined,
  }
}
