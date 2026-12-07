import type { Draft } from '@/application'
import type { ApplicationConfig, CustomerApi, DraftRequest, EvidenceApplication, ReliefForm } from '@/customerApi'
import { awarenessDateLabel, awarenessTimeLabel } from './applicationDates'
import { documentNames, questionnaireAnswers, questionnaireQuestions, type SnapshotSection, type TestPackage } from './submissionDocuments'

export const isGeneratedApplication = (name: string | null) => /^(피해구제신청서|책임분담신청서와문진표)-[0-9a-f]{16}\.pdf$/.test(name ?? '')
export const evidenceApplicationSteps = 6
export type EvidenceQuestion = typeof questionnaireQuestions[number][0]
export type EvidenceAnswer = keyof typeof questionnaireAnswers
export type EvidenceQuestionnaire = Partial<Record<EvidenceQuestion, EvidenceAnswer>>
const section = (title: string, rows: [string, string][]): SnapshotSection => ({
  title,
  items: rows.map(([label, value]) => ({ label, value })),
})

export const evidenceNarrative = (data: EvidenceApplication) => data.relief?.narrative || data.police?.narrative || ''

export function evidencePacket(data: EvidenceApplication, questionnaire: EvidenceQuestionnaire, consent: string): TestPackage {
  const { relief, police, recognizedAt, compensationTransfers } = data
  if (!relief) throw new Error('피해구제신청서를 다시 올려 주세요.')
  const now = new Date().toISOString()
  const occurrenceDate = relief.transfers.map(({ at }) => at.slice(0, 10)).filter(Boolean).sort()[0] ?? ''
  const total = compensationTransfers.reduce((sum, transfer) => sum + transfer.amount, 0)
  return {
    attachments: [],
    supplements: {},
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
        section('거래 확인 내역', [['성명', relief.name], ['거래를 확인한 일시', recognizedAt.replace('T', ' ')]]),
        section('사고 관련 확인 사항', questionnaireQuestions.map(([key, label]) => {
          const answer = questionnaire[key]
          return [label, answer ? questionnaireAnswers[answer] : '']
        })),
      ] },
    ],
  }
}

export function evidenceDraftRequest(draft: Draft, config: ApplicationConfig): DraftRequest {
  if (!draft.remote) throw new Error('서버 신청 정보를 다시 열어 주세요.')
  const { remote, extractedApplication: data, ...customerDraft } = draft
  const relief = data?.relief
  const narrative = data ? evidenceNarrative(data) : ''
  const form: ReliefForm = relief ? {
    applicant: { name: relief.name, birthDate: relief.birth, address: relief.address, phone: relief.mobile, email: relief.email },
    victimAccountTransfers: relief.transfers.map(({ amount, at }) => ({
      financialInstitution: relief.debitBank, branch: relief.branch, assetType: '원화',
      accountInfo: relief.debitAccount, holderName: relief.name, transferredAt: at || undefined, amount,
    })),
    fraudAccountDeposits: relief.transfers.map(({ bank, account, holder, amount }) => ({
      financialInstitution: bank, accountInfo: account, holderName: holder, amount,
    })),
    refundAssetAccount: { financialInstitution: relief.refundBank, accountInfo: relief.refundAccount, holderName: relief.refundHolder },
    applicationReason: narrative,
    refundAccountNumber: relief.refundAccount,
  } : {}
  return {
    version: remote.version,
    transactionSelectionMode: 'EVIDENCE_ONLY',
    transactionIds: [],
    incidentDescription: narrative,
    reliefApplicationForm: form,
    customerDraft: { ...customerDraft, step: 3 },
    compensationForm: data && relief ? {
      firstRecognizedAt: data.recognizedAt,
      incidentDescription: narrative,
      additionalNotes: '',
      schemaVersion: config.schemaVersion,
      questionnaire: draft.evidenceQuestionnaire ?? {},
      evidenceTransfers: data.compensationTransfers,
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
