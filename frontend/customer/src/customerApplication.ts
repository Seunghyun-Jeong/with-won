import { requireTransactionSelection, restoreDraft, selectedTransactions, type Draft, type Procedure, type Transaction } from './application'
import type { ApiAccount, ApiIncidentDetail, ApiTransaction, ApplicationConfig, ApplicationType, CustomerApi, DraftRequest, ReliefForm } from './customerApi'
import type { ApplicationApplicant } from './customerProfile'
import { evidenceUploadStep } from './screens/relief-application/application/evidenceApplication'
import { loadAttachment, saveAttachmentBlob } from './screens/relief-application/application/attachmentStore'
import { checkAnswers, formModel, questionnaireAnswers, questionnairePayload, type AttachmentKey, type QuestionnaireAnswer } from './screens/relief-application/application/submissionDocuments'

export const applicationTypes: Record<Procedure, ApplicationType> = { refund: 'REFUND', compensation: 'COMPENSATION' }
export const procedureFor = (type: string): Procedure | undefined =>
  type === 'REFUND' || type === 'RELIEF' ? 'refund' : type === 'COMPENSATION' ? 'compensation' : undefined

const documentTypes: Record<AttachmentKey, string> = { id: 'ID_CARD', police: 'INCIDENT_CONFIRMATION' }
const isoDateTime = (value: string) => value.length >= 16 ? value : undefined
const amount = (value: string) => value.trim() ? Number(value) : undefined

export function ledgerTransactions(items: ApiTransaction[], accounts: ApiAccount[]): Transaction[] {
  const numbers = new Map(accounts.map(({ accountId, accountNumber }) => [accountId, accountNumber]))
  return items.flatMap((item) => {
    const account = numbers.get(item.accountId)
    if (!account) return []
    const [date, time] = item.transactedAt.split('T')
    return [{
      id: item.transactionId, account, date, time: time?.slice(0, 5), amount: Number(item.amount),
      disabled: !item.selectable,
      recipient: { bank: item.counterpartyBank ?? '금융회사 미확인', account: item.maskedRecipient ?? '계좌번호 미확인' },
    }]
  })
}

export function draftRequest(draft: Draft, applicant: ApplicationApplicant, config: ApplicationConfig, followUp = false): DraftRequest {
  if (!draft.remote) throw new Error('서버 신청 정보를 다시 열어 주세요.')
  const model = formModel(draft, applicant)
  const value = (key: string) => model.value({ key, label: '' })
  const selected = selectedTransactions(draft)
  const { remote, ...customerDraft } = draft
  const historySelection = draft.refundAccountSelection?.kind === 'history' ? draft.refundAccountSelection : undefined
  if (historySelection) {
    customerDraft.refundAccountSelection = { kind: 'history', entry: historySelection.entry }
  }
  const answers: { itemCode: string; answer: string }[] = []
  for (const item of config.checkItems) {
    const answer = Object.entries(checkAnswers).find(([, label]) => label === value(item.itemCode))?.[0]
    if (answer) answers.push({ itemCode: item.itemCode, answer })
    else if (item.answerType === 'CHECKBOX') answers.push({ itemCode: item.itemCode, answer: 'NO' })
  }

  return {
    version: remote.version,
    applicationTypes: followUp ? draft.procedures.map((procedure) => applicationTypes[procedure]) : undefined,
    incidentDescription: value('story'),
    transactionSelectionMode: 'LEDGER',
    transactionIds: followUp ? undefined : draft.transactions,
    refundAccountSourceVersionId: historySelection?.entry.sourceVersionId,
    customerDraft,
    reliefApplicationForm: {
      applicant: { name: applicant.name, birthDate: value('birth'), address: value('address'),
        phone: value('mobile'), email: value('email'), telephone: value('telephone') },
      victimAccountTransfers: selected.map((transaction) => {
        const prefix = `transaction.${transaction.date}T${transaction.time ?? ''}.`
        return {
          financialInstitution: value('debitBank'), branch: value('debitBranch'),
          assetType: value('asset'), accountInfo: value('debitAccount'), holderName: value('debitOwner'),
          transferredAt: isoDateTime(value(prefix + 'sentAt')), amount: transaction.amount,
          virtualAssetTypeAndQuantity: value(prefix + 'sentAsset') || undefined,
        }
      }),
      fraudAccountDeposits: selected.map((transaction) => {
        const tx = `transaction.${transaction.date}T${transaction.time ?? ''}.`
        const recipient = `recipient.${transaction.recipient.bank}.${transaction.recipient.account}.`
        return {
          financialInstitution: value(recipient + 'bank'), accountInfo: value(recipient + 'account'),
          holderName: value(recipient + 'owner'), depositedAt: isoDateTime(value(tx + 'incomingAt')),
          amount: amount(value(tx + 'incomingAmount')), virtualAssetTypeAndQuantity: value(tx + 'incomingAsset') || undefined,
        }
      }),
      refundAssetAccount: {
        financialInstitution: value('refundBank'), accountInfo: value('refundAccount'), holderName: value('refundOwner'),
      },
      applicationReason: value('story'),
      refundAccountNumber: value('refundAccount'),
    },
    compensationForm: draft.procedures.includes('compensation') ? {
      firstRecognizedAt: [value('incident'), value('incidentTime')].filter(Boolean).join('T'),
      incidentDescription: value('story'), additionalNotes: value('notes'), schemaVersion: config.schemaVersion, answers,
      questionnaire: questionnairePayload((key) => (Object.keys(questionnaireAnswers) as QuestionnaireAnswer[])
        .find((code) => questionnaireAnswers[code] === value(key)), value),
      unauthorizedTransferConfirmed: value('unauthorizedTransferConfirmed') === '예',
    } : undefined,
  }
}

export async function syncDraftEvidence(api: CustomerApi, draft: Draft) {
  if (!draft.remote) return draft
  const { incidentId } = draft.remote
  const types = draft.procedures.map((procedure) => applicationTypes[procedure])
  const existing = await api.evidence(incidentId)
  const attachments = { ...draft.documents.attachments }
  for (const key of Object.keys(documentTypes) as AttachmentKey[]) {
    const file = attachments[key]
    const previous = existing.filter((item) => item.documentType === documentTypes[key])
    if (file && !previous.some(({ evidenceFileId }) => evidenceFileId === file.evidenceFileId)) {
      const blob = await loadAttachment(file.id)
      if (!blob) throw new Error(`${file.name} 파일을 다시 첨부해 주세요.`)
      const uploaded = await api.upload(incidentId, blob, file.name, documentTypes[key], types)
      attachments[key] = { ...file, evidenceFileId: uploaded.evidenceFileId }
    }
    for (const old of previous) {
      if (old.evidenceFileId !== attachments[key]?.evidenceFileId) await api.deleteEvidence(incidentId, old.evidenceFileId)
    }
  }
  return { ...draft, documents: { ...draft.documents, attachments } }
}

export async function restoreServerDraft(api: CustomerApi, incident: ApiIncidentDetail, config: ApplicationConfig,
  accounts: ApiAccount[], options?: { followUp?: Procedure }) {
  const form = latestDraftForm(incident)
  const saved = form?.customerDraft
  const draft = restoreDraft(saved ?? {})
  if (draft.refundAccountSelection?.kind === 'history') {
    draft.refundAccountSelection = { ...draft.refundAccountSelection, account: form?.refundAssetAccount }
    if (!draft.refundAccountSelection.account && draft.step > 7) draft.step = 7
  }
  draft.documents.attachments = { ...draft.documents.attachments }
  const selected = incident.incidentTransactions.filter(({ reviewStatus }) => reviewStatus !== 'REJECTED').map(({ transactionId }) => transactionId)
  const privacyConsent = config.consentForms.filter(({ consentType }) => consentType !== 'SUBMISSION')
    .every(({ consentType, consentVersion }) => incident.consents.some(({ consentType: type, policyVersion }) =>
      type === consentType && (!draft.evidenceIntake || policyVersion === consentVersion)))
  const procedures = incident.applications.filter(({ status }) => status === 'DRAFT')
    .flatMap(({ applicationType }) => procedureFor(applicationType) ?? [])
  draft.procedures = options?.followUp ? [options.followUp] : procedures
  draft.privacyConsent = privacyConsent
  if (!saved && privacyConsent) draft.step = 3
  draft.documents.submissionId ||= crypto.randomUUID()
  const ledger = ledgerTransactions(await api.transactions(incident.incidentId), accounts)
  draft.remote = { incidentId: incident.incidentId, version: incident.version, transactions: ledger, checkItems: config.checkItems }
  draft.transactions = draft.evidenceIntake ? saved?.transactions ?? selected : selected
  if (!accounts.some(({ accountNumber }) => accountNumber === draft.debitAccount)) {
    draft.debitAccount = ledger.find(({ id, disabled }) => id != null && !disabled && selected.includes(id))?.account ?? ''
  }
  if (incident.incidentStatus === 'DRAFT' && draft.evidenceIntake) {
    draft.step = privacyConsent ? Math.min(draft.step < 3 ? 3 : draft.step, evidenceUploadStep) : 2
    return requireTransactionSelection(draft)
  }
  if (!saved && incident.incidentStatus !== 'DRAFT') {
    const original = incident.applicationFormVersions.find(({ versionType }) =>
      versionType === 'SUBMITTED' || versionType === 'CONFIRMED')
    const form = original && JSON.parse(original.formData) as ReliefForm | undefined
    if (form) {
      draft.refundAccount = form.refundAccountNumber ?? ''
      if (form.refundAssetAccount && !accounts.some(({ accountNumber }) => accountNumber === draft.refundAccount)) {
        draft.refundAccountSelection = { kind: 'manual', account: form.refundAssetAccount }
        draft.refundAccount = ''
      }
      draft.story = form.applicationReason ?? ''
      draft.occurrenceDate = form.victimAccountTransfers?.[0]?.transferredAt?.slice(0, 10) ?? ''
      draft.documents.values = {
        ...(form.refundAssetAccount?.accountInfo ? { refundAccount: form.refundAssetAccount.accountInfo } : {}),
      }
      draft.step = 6
    }
  }
  const uploaded = await api.evidence(incident.incidentId)
  for (const key of Object.keys(documentTypes) as AttachmentKey[]) {
    const file = uploaded.find(({ documentType }) => documentType === documentTypes[key])
    if (!file) {
      delete draft.documents.attachments[key]
      continue
    }
    const id = `customer-evidence-${incident.incidentId}-${file.evidenceFileId}`
    const blob = await api.download(incident.incidentId, file.evidenceFileId)
    await saveAttachmentBlob(id, blob)
    draft.documents.attachments[key] = {
      id, name: file.originalName ?? documentTypes[key], size: blob.size,
      kind: file.mimeType === 'application/pdf' ? 'pdf' : 'image', evidenceFileId: file.evidenceFileId,
    }
  }
  return requireTransactionSelection(draft)
}

export function latestDraftForm(incident: ApiIncidentDetail): (ReliefForm & { customerDraft?: Partial<Draft> }) | undefined {
  const application = incident.applications.find(({ status }) => status === 'DRAFT')
  const version = incident.applicationFormVersions.filter((item) =>
    item.versionType === 'DRAFT' && item.applicationId === application?.applicationId).sort((a, b) => b.versionNo - a.versionNo)[0]
  return version ? JSON.parse(version.formData) : undefined
}
