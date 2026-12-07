import { selectedTransactions, type Draft, type Procedure, type Transaction } from '@/application'
import type { ApplicationConfig, CustomerApi, DraftRequest, EvidenceApplication, EvidenceTransfer, ReliefForm } from '@/customerApi'
import { awarenessDateLabel, awarenessTimeLabel } from './applicationDates'
import { documentNames, questionnaireAnswers, questionnaireNotes, questionnairePayload, questionnaireQuestions, questionnaireTransactionFields,
  type QuestionnaireAnswer, type QuestionnaireDetailKey, type QuestionnaireKey, type SnapshotSection, type TestPackage } from './submissionDocuments'

export const isGeneratedApplication = (name: string | null) => /^(피해구제신청서|책임분담신청서와문진표)-[0-9a-f]{16}\.pdf$/.test(name ?? '')
export const evidenceUploadStep = 6
export const evidenceDetailsStep = 7
export const evidenceQuestionnaireStep = 8
export const evidenceReviewStep = 9

export function evidenceApplicationSteps(procedures: readonly Procedure[]) {
  const review = procedures.includes('compensation') ? evidenceReviewStep : evidenceQuestionnaireStep
  return { questionnaire: evidenceQuestionnaireStep, review, totalSteps: review + 1 }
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

const digits = (account: string) => account.replace(/\D/g, '')
const ledgerTimestamp = (transaction: Transaction) => transaction.time ? transaction.date + 'T' + transaction.time : ''

export function matchEvidenceTransactions(draft: Draft, source = draft.extractedApplication) {
  const selected = selectedTransactions(draft)
  const relief = source?.relief
  const accountMatches = !relief?.debitAccount || digits(relief.debitAccount) === digits(draft.debitAccount)
  const sourceTransfers = accountMatches ? relief?.transfers ?? [] : []
  const matches = (transaction: Transaction, transfer: EvidenceTransfer) => {
    if (transaction.amount !== transfer.amount) return false
    if (transfer.at && !transfer.at.startsWith(ledgerTimestamp(transaction) || transaction.date)) return false
    const visibleSuffix = transaction.recipient.account.match(/\d{3,}$/)?.[0]
    return !transfer.account || !visibleSuffix || digits(transfer.account).endsWith(visibleSuffix)
  }
  return selected.map((transaction) => {
    const candidates = sourceTransfers.filter((transfer) => matches(transaction, transfer))
    const candidate = candidates.length === 1 ? candidates[0] : undefined
    const sourceTransfer = candidate && selected.filter((other) => matches(other, candidate)).length === 1 ? candidate : undefined
    const transfer: EvidenceTransfer = {
      at: ledgerTimestamp(transaction) || sourceTransfer?.at || '',
      bank: sourceTransfer?.bank || transaction.recipient.bank,
      account: sourceTransfer?.account || transaction.recipient.account,
      holder: sourceTransfer?.holder ?? '',
      amount: transaction.amount,
    }
    return { transaction, transfer, matched: Boolean(sourceTransfer),
      compensation: Boolean(sourceTransfer && source?.compensationTransfers.some((item) =>
        item.at === sourceTransfer.at && item.amount === sourceTransfer.amount && item.account === sourceTransfer.account)) }
  })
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

export function evidencePacket(data: EvidenceApplication, questionnaire: EvidenceQuestionnaire, consent: string): TestPackage {
  const { relief, police, recognizedAt, compensationTransfers } = data
  if (!relief) throw new Error('피해구제신청서를 다시 올려 주세요.')
  const now = new Date().toISOString()
  const occurrenceDate = evidenceOccurrenceDate(data)
  const total = compensationTransfers.reduce((sum, transfer) => sum + transfer.amount, 0)
  return {
    attachments: [],
    supplements: {},
    unauthorizedTransferConfirmed: questionnaire.unauthorizedTransferConfirmed === true,
    signature: { name: relief.name, signedAt: now, consents: [consent] },
    submittedAt: now,
    forms: [
      { title: documentNames.compensation, sections: [
        section('신청인', [
          ['성명', relief.name], ['생년월일', relief.birth], ['휴대전화번호', relief.mobile], ['전자우편주소', relief.email],
        ]),
        section('피해 거래', [
          ['출금 계좌번호 또는 계정정보', relief.debitAccount],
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
        section('사고 경위', [['피해 경위 및 신청사유', evidenceNarrative(data)]]),
      ] },
      { title: documentNames.questionnaire, sections: [
        section('거래 확인 내역', [
          ['성명', relief.name], ['거래를 확인한 일시', recognizedAt.replace('T', ' ')],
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

export function evidenceDraftRequest(draft: Draft, config: ApplicationConfig): DraftRequest {
  if (!draft.remote) throw new Error('서버 신청 정보를 다시 열어 주세요.')
  const { remote, extractedApplication: data, ...customerDraft } = draft
  const relief = data?.relief
  const narrative = data ? evidenceNarrative(data) : ''
  const includesCompensation = draft.procedures.includes('compensation')
  const rows = matchEvidenceTransactions(draft)
  const compensation = includesCompensation ? rows.filter((row) => row.compensation) : []
  const scoped = !draft.procedures.includes('refund') && compensation.length ? compensation : rows
  const refund = evidenceRefundAccount(draft)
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
    compensationTransactionIds: data && relief ? compensation.flatMap(({ transaction }) => transaction.id ?? []) : undefined,
    incidentDescription: narrative,
    reliefApplicationForm: form,
    customerDraft: { ...customerDraft, step: Math.min(draft.step, evidenceUploadStep) },
    compensationForm: includesCompensation && data && relief ? {
      firstRecognizedAt: data.recognizedAt,
      incidentDescription: narrative,
      additionalNotes: '',
      schemaVersion: config.schemaVersion,
      questionnaire: questionnairePayload((key) => draft.evidenceQuestionnaire?.[key], (key) => draft.evidenceQuestionnaire?.[key]),
      unauthorizedTransferConfirmed: draft.evidenceQuestionnaire?.unauthorizedTransferConfirmed === true,
      evidenceTransfers: compensation.map(({ transfer }) => transfer),
    } : undefined,
  }
}

export async function uploadEvidenceApplicationPdf(api: CustomerApi, incidentId: number, pdf: Blob) {
  const digest = await crypto.subtle.digest('SHA-256', await pdf.arrayBuffer())
  const fingerprint = Array.from(new Uint8Array(digest).slice(0, 8), (byte) => byte.toString(16).padStart(2, '0')).join('')
  const filename = '책임분담신청서와문진표-' + fingerprint + '.pdf'
  const previous = (await api.evidence(incidentId)).filter(({ documentType, originalName }) =>
    documentType === 'EVIDENCE' && isGeneratedApplication(originalName))
  const uploaded = previous.find(({ originalName }) => originalName === filename)
    ?? await api.upload(incidentId, pdf, filename, 'EVIDENCE', ['COMPENSATION'])
  for (const item of previous) {
    if (item.evidenceFileId !== uploaded.evidenceFileId) await api.deleteEvidence(incidentId, item.evidenceFileId)
  }
}

export async function waitForEvidencePrecheck(api: CustomerApi, incidentId: number, current: () => boolean) {
  const requiredTypes = ['RELIEF_APPLICATION', 'INCIDENT_CONFIRMATION']
  for (let attempt = 0; attempt < 16 && current(); attempt++) {
    const { evidences } = await api.prechecks(incidentId)
    const outstanding = requiredTypes.map((type) => evidences.filter(({ documentType }) => documentType === type))
      .filter((alternatives) => !alternatives.some(({ canProceed }) => canProceed))
    if (!outstanding.length) return
    const uncheckable = outstanding.find((alternatives) => !alternatives.some(({ status }) => status === 'CHECKING'))
    if (uncheckable) {
      const blocked = uncheckable.find(({ status }) => status === 'BLOCKED')
      throw new Error(blocked?.reasons[0]?.message ?? '서류와 외부 AI 동의 상태를 확인해 주세요.')
    }
    if (attempt < 15) await new Promise<void>((resolve) => window.setTimeout(resolve, 2000))
  }
  if (current()) throw new Error('서류 사전 점검 중이에요. 잠시 후 제출을 다시 눌러 주세요.')
}
