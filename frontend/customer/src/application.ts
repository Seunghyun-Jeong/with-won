import { configureStore, createSlice, type PayloadAction } from '@reduxjs/toolkit'
import { demandAccounts, stoppedAccount } from './screens/bank/demoAccounts'

type Draft = {
  step: number
  procedures: string[]
  debitAccount: string
  refundAccount: string
  transactions: number[]
  incident: string
  story: string
  notes: string
  files: Record<string, string>
  confirmed: boolean
}

type Submission = {
  submittedAt: string | null
  receiptNumber?: string
  summary?: {
    procedures: string[]
    transactionCount: number
    total: number
    documentCount: number
  }
}

const initialDraft: Draft = {
  step: 2,
  procedures: ['환급'],
  debitAccount: '',
  refundAccount: '',
  transactions: [],
  incident: '2026-11-18T14:40',
  story: '',
  notes: '',
  files: {},
  confirmed: false,
}

const slice = createSlice({
  name: 'application',
  initialState: initialDraft,
  reducers: {
    update: (state, action: PayloadAction<Partial<Draft>>) => ({ ...state, ...action.payload }),
    reset: () => ({ ...initialDraft }),
  },
})

const store = configureStore({ reducer: { application: slice.reducer } })

const steps = [
  '신청 자격 확인',
  '피해 출금계좌 선택',
  '피해 거래 선택',
  '사기이용계좌 확인',
  '피해자 정보 확인',
  '피해 경위 작성',
  '환급받을 계좌 확인',
  '증빙서류 첨부',
  '신청 내용 최종 확인',
  '전자서명 및 제출',
  '접수 완료',
] as const

const evidenceDocuments = [
  { name: '신분증 사본', required: true },
  { name: '사건사고사실확인원', required: false },
  { name: '본인서명사실확인서', required: false },
] as const

type Transaction = {
  amount: number
  time: string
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

function restoreDraft(saved: Partial<Draft>): Draft {
  return {
    ...initialDraft,
    ...saved,
    step: saved.debitAccount === undefined ? 2 : (saved.step ?? 2),
    debitAccount: saved.debitAccount ?? transactions[saved.transactions?.[0] ?? -1]?.account ?? '',
  }
}

function selectedTransactions(draft: Draft) {
  return draft.transactions
    .map((index) => transactions[index])
    .filter((entry) => entry?.account === draft.debitAccount && !entry.disabled)
}

const won = (amount: number) => `${amount.toLocaleString('ko-KR')}원`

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
  evidenceDocuments,
  transactions,
  selectedTransactions,
  restoreDraft,
  won,
  recentSubmissions,
  type Draft,
  type Submission,
}
