import { configureStore, createSlice, type PayloadAction } from '@reduxjs/toolkit'
import type { RefundAccountDetails, RefundAccountHistoryEntry } from './customerApi'
import { demandAccounts, stoppedAccount } from './screens/bank/demoAccounts'
import type { DocumentDraft, TestPackages } from './screens/relief-application/application/submissionDocuments'
import type { CaseProgress } from './screens/relief-application/cases/caseHistory'
import type { EvidenceApplication } from './customerApi'

export const procedureNames = {
  refund: '피해금 환급',
  compensation: '자율배상',
} as const

export type Procedure = keyof typeof procedureNames

export const applicationProcedures = ['refund', 'compensation'] as const satisfies readonly Procedure[]
export const applicationProcedureLabel = applicationProcedures.map((id) => procedureNames[id]).join(' · ')

export type RefundAccountSelection =
  | { kind: 'manual'; account: RefundAccountDetails }
  | { kind: 'history'; entry: RefundAccountHistoryEntry; account?: RefundAccountDetails }

type Draft = {
  step: number
  privacyConsent: boolean
  procedures: readonly Procedure[]
  debitAccount: string
  refundAccount: string
  refundAccountSelection?: RefundAccountSelection
  transactions: number[]
  victimConfirmed?: boolean
  occurrenceDate: string
  incident: string
  story: string
  notes: string
  confirmed: boolean
  documents: DocumentDraft
  evidenceIntake?: boolean
  extractedApplication?: EvidenceApplication
  evidenceSourceKey?: string
  evidenceTransferConfirmed?: boolean
  remote?: { incidentId: number; version: number; transactions: Transaction[] }
}

type Submission = {
  submittedAt: string | null
  receiptNumber?: string
  incidentId?: number
  testPackages?: TestPackages
  progress?: Partial<CaseProgress>
  summary?: {
    procedures: string[]
    transactionCount: number
    total: number
    documentCount: number
  }
  form?: {
    incident: string
    story: string
    directTransfer?: 'yes' | 'no'
    evidence: { title: string; name: string }[]
  }
}

const emptyDocuments: DocumentDraft = { values: {}, earlier: {}, attachments: {}, supplements: {} }

const initialDraft: Draft = {
  step: 2,
  privacyConsent: false,
  procedures: applicationProcedures,
  debitAccount: '',
  refundAccount: '',
  transactions: [],
  occurrenceDate: '',
  incident: '',
  story: '',
  notes: '',
  confirmed: false,
  documents: emptyDocuments,
}

const slice = createSlice({
  name: 'application',
  initialState: initialDraft,
  reducers: {
    update: (state, action: PayloadAction<Partial<Draft>>) => ({ ...state, ...action.payload }),
    reset: (_state, action: PayloadAction<string>) => ({
      ...initialDraft,
      documents: { ...emptyDocuments, submissionId: action.payload },
    }),
  },
})

const store = configureStore({ reducer: { application: slice.reducer } })

const steps = [
  '신청 자격 확인',
  '개인정보 수집·이용 동의',
  '피해 출금계좌 선택',
  '피해 거래 선택',
  '사기이용계좌 및 피해자 정보 확인',
  '피해 경위 작성',
  '환급받을 계좌 확인',
  '서류 준비',
  '신청 내용 최종 확인',
  '전자서명 및 제출',
  '신청 완료',
] as const

type Transaction = {
  id?: number
  amount: number
  time?: string
  date: string
  account: string
  recipient: { bank: string; account: string }
  disabled?: boolean
}

const recipient = { bank: '신한은행', account: '110-•••-•••842' }
const transactions: Transaction[] = [
  {
    amount: 1_200_000,
    time: '14:12',
    date: '2026-11-18',
    account: stoppedAccount.number,
    recipient,
  },
  { amount: 800_000, time: '14:19', date: '2026-11-18', account: stoppedAccount.number, recipient },
  {
    amount: 350_000,
    time: '15:03',
    date: '2026-11-17',
    account: demandAccounts[1].number,
    recipient,
    disabled: true,
  },
]

function restoreDraft(saved: Partial<Draft> & {
  files?: Record<string, string>
  evidenceQuestionnaire?: { unauthorizedTransferConfirmed?: boolean }
}): Draft {
  const legacy = saved.privacyConsent === undefined
  const savedStep = saved.debitAccount === undefined ? 2 : (saved.step ?? 2)
  const values = { ...saved.documents?.values }
  for (const key of ['birth', 'address', 'mobile']) {
    if (!values[key]?.trim()) delete values[key]
  }

  return {
    procedures: saved.procedures?.length ? saved.procedures : applicationProcedures,
    step: legacy && savedStep < 5 ? savedStep + 1 : Math.min(savedStep, saved.documents ? 9 : 8),
    privacyConsent: saved.privacyConsent === true,
    debitAccount: saved.debitAccount ?? transactions[saved.transactions?.[0] ?? -1]?.account ?? '',
    refundAccount: saved.refundAccount ?? '',
    transactions: saved.transactions ?? [],
    victimConfirmed: saved.victimConfirmed,
    occurrenceDate: saved.occurrenceDate ?? '',
    incident: !saved.documents && saved.incident === '2026-11-18T14:40' && !saved.story
      ? ''
      : saved.incident ?? '',
    story: saved.story ?? '',
    notes: saved.notes ?? '',
    confirmed: saved.confirmed ?? false,
    evidenceIntake: saved.evidenceIntake,
    extractedApplication: saved.extractedApplication,
    evidenceSourceKey: saved.evidenceSourceKey,
    refundAccountSelection: saved.refundAccountSelection,
    evidenceTransferConfirmed: saved.evidenceTransferConfirmed ?? saved.evidenceQuestionnaire?.unauthorizedTransferConfirmed,
    documents: {
      ...emptyDocuments,
      legacyAttachmentNames: { id: saved.files?.['신분증 사본'], police: saved.files?.['사건사고사실확인원'] },
      ...saved.documents,
      values,
    },
  }
}

function requireTransactionSelection(draft: Draft): Draft {
  if (draft.step <= 3) return draft
  if (!draft.debitAccount) return { ...draft, step: 3, transactions: [], victimConfirmed: false }
  if (!selectedTransactions(draft).length) return { ...draft, step: 4, transactions: [], victimConfirmed: false }
  return draft
}

function selectedTransactions(draft: Pick<Draft, 'debitAccount' | 'transactions'> & { remote?: Pick<NonNullable<Draft['remote']>, 'transactions'> }) {
  const entries = draft.remote?.transactions ?? transactions
  return draft.transactions
    .map((id) => draft.remote ? entries.find((entry) => entry.id === id) : entries[id])
    .filter((entry): entry is Transaction => Boolean(entry && entry.account === draft.debitAccount && !entry.disabled))
}

const won = (amount: number) => `${amount.toLocaleString('ko-KR')}원`
export const displayReceiptNumber = (number: string) => number.replace(/^WO-TEST-/, 'WO-')
export type SaveApplicationDraft = (next?: Draft, showConfirmation?: boolean) => Promise<boolean>

function recentSubmissions(submissions: Submission[], now = new Date()) {
  const cutoff = new Date(now.getFullYear(), now.getMonth() - 6, 1)
  const lastDay = new Date(cutoff.getFullYear(), cutoff.getMonth() + 1, 0).getDate()
  cutoff.setDate(Math.min(now.getDate(), lastDay))
  return submissions.filter(({ submittedAt }) => {
    if (!submittedAt) return true
    const date = new Date(submittedAt)
    return date >= cutoff && date <= now
  })
}

export {
  slice,
  store,
  steps,
  transactions,
  selectedTransactions,
  restoreDraft,
  requireTransactionSelection,
  won,
  recentSubmissions,
  type Draft,
  type Submission,
  type Transaction,
}
