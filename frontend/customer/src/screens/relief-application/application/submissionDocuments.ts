import { type Draft, type Procedure, selectedTransactions } from '@/application'
import { validContactEmail, type ApplicationApplicant } from '@/customerProfile'
import type { ApiCheckItem } from '@/customerApi'
import { demandAccounts } from '@/screens/bank/demoAccounts'
import {
  awarenessDateHelp,
  awarenessDateIssue,
  awarenessDateLabel,
  awarenessTimeLabel,
  awarenessTimeRequired,
  compensationDateIssue,
  compensationStartDate,
  earliestAwarenessDate,
  koreaToday,
  validApplicationDate,
  validAwarenessTime,
} from './applicationDates'

export const documentNames = {
  id: '신분증 사본',
  refund: '피해구제신청서',
  compensation: '비대면 금융사고 책임분담 신청서',
  questionnaire: '비대면 금융사고 문진표',
  police: '사건사고사실확인원',
} as const

export const applicationNames = {
  refund: '보이스피싱 피해구제',
  compensation: '비대면 금융사고 책임분담 (자율배상)',
} satisfies Record<Procedure, string>

export const officialFormUrl = 'https://www.law.go.kr/LSW/flDownload.do?bylClsCd=110202&flSeq=170198407'
export const refundDeclaration =
  '「전기통신금융사기 피해 방지 및 피해자산 환급에 관한 특별법」 제3조제1항 및 같은 법 시행령 제3조제1항에 따라 위와 같이 피해구제를 신청합니다.'

const refundFalseApplicationNotice =
  '거짓으로 피해구제를 신청하면 법 제16조제1호에 따라 3년 이하의 징역 또는 3천만원 이하의 벌금을 받을 수 있습니다.'

export const requiredAttachmentKeys = ['id', 'police'] as const
export type AttachmentKey = (typeof requiredAttachmentKeys)[number]
export type DocumentKey = keyof typeof documentNames
export type FormKey = Procedure | 'questionnaire'
export type Attachment = { id: string; name: string; size: number; kind: 'image' | 'pdf'; evidenceFileId?: number }
export const supplementNames = ['진술조서', '이체확인증', '기타 추가 자료'] as const
export type SupplementName = (typeof supplementNames)[number]
export type Supplements = Partial<Record<SupplementName, Attachment | null>>

export type DocumentDraft = {
  values: Record<string, string>
  earlier: Record<string, string>
  attachments: Partial<Record<AttachmentKey, Attachment>>
  legacyAttachmentNames?: Partial<Record<AttachmentKey, string>>
  supplements: Partial<Record<Procedure, Supplements>>
  questionnaireConfirmed?: string
  submissionId?: string
}

export type SnapshotSection = { title: string; note?: string; items: { label: string; value: string }[] }
export const refundRequirements: SnapshotSection = {
  title: '첨부서류 및 수수료',
  items: [
    { label: '첨부서류', value: '피해자의 신분증 사본 1부' },
    { label: '수수료', value: '없음' },
  ],
}
export type PackageSnapshot = {
  forms: { title: string; sections: SnapshotSection[] }[]
  attachments: { title: string; file: Attachment }[]
  supplements: Supplements
  unauthorizedTransferConfirmed?: boolean
}
export type TestSignature = { name: string; signedAt: string; consents: string[] }
export type TestPackage = PackageSnapshot & {
  signature: TestSignature
  submittedAt: string
  followUp?: Supplements
}
export type TestPackages = Partial<Record<Procedure, TestPackage>>
export type ReviewedPdfs = Partial<Record<Procedure, Blob>>

export function withWonPdfAllowed(packet: PackageSnapshot) {
  if (packet.unauthorizedTransferConfirmed !== undefined) return packet.unauthorizedTransferConfirmed
  const questionnaire = packet.forms.find(({ title }) => title === documentNames.questionnaire)
  const answers = questionnaire?.sections.find(({ title }) => title === '사고 관련 확인 사항')?.items
  return answers?.[0]?.label.startsWith('본인이 해당 이체를 직접 실행') && answers[0].value === '아니오'
    && answers[1]?.label.startsWith('본인이 해당 이체에 동의하거나 승인') && answers[1].value === '아니오'
}

export type Field = {
  key: string
  label: string
  type?: 'date' | 'datetime-local' | 'time' | 'tel' | 'email' | 'amount' | 'textarea'
  minDate?: string
  confirmTime?: boolean
  allowDateOnly?: boolean
  validateOnSave?: boolean
  error?: string
  optional?: boolean
  bank?: boolean
  calculated?: boolean
  readOnly?: boolean
  checkbox?: boolean
  choices?: readonly string[]
  suggestions?: readonly string[]
  hint?: string
}
export type FormSection = { title: string; fields: Field[]; note?: string }

export function isRequiredInput(item: Field) {
  return !item.optional && !item.bank && !item.calculated && !item.readOnly
}

export function requiredInputMessage(label: string, action: '입력' | '선택' | '첨부') {
  if (label.endsWith('?')) return `${action}해 주세요.`
  const last = label.replace(/[^가-힣0-9]/g, '').slice(-1)
  const hasFinal = /[가-힣]/.test(last)
    ? (last.charCodeAt(0) - '가'.charCodeAt(0)) % 28 !== 0
    : /^[013678]$/.test(last)
  return `${label}${hasFinal ? '을' : '를'} ${action}해 주세요.`
}

const field = (key: string, label: string, options: Omit<Field, 'key' | 'label'> = {}): Field => ({
  key,
  label,
  ...options,
})

const name = field('name', '성명', { readOnly: true })
const birth = field('birth', '생년월일', { type: 'date' })
const mobile = field('mobile', '휴대전화번호', { type: 'tel' })
const email = field('email', '전자우편주소', { type: 'email', optional: true })
const debitAccount = field('debitAccount', '출금 계좌번호 또는 계정정보')
const occurrenceField = field('occurrenceDate', '사고 발생일', { type: 'date' })
const incidentTimeField = field('incidentTime', awarenessTimeLabel, { type: 'time' })
const story = field('story', '피해 경위 및 신청사유', { type: 'textarea' })
const notes = field('notes', '기타 참고사항', { type: 'textarea', optional: true })
const total = field('total', '이체 피해액 합계', {
  type: 'amount',
  calculated: true,
  hint: '거래별 금액을 수정하면 합계도 바뀌어요.',
})
const agency = field('agency', '수사기관')
const reportDate = field('reportDate', '수사기관 신고일', { type: 'date' })
const reportNumber = field('reportNumber', '경찰 사건번호', { optional: true })
const stoppedAt = field('stoppedAt', '지급정지 요청 일시', {
  type: 'datetime-local',
  confirmTime: true,
  optional: true,
})
const checkedAt = field('checkedAt', '거래를 확인한 일시', { type: 'datetime-local' })
const checkChannel = {
  key: 'checkChannel',
  label: '거래 확인 경로',
  choices: ['우리WON뱅킹 거래내역', '은행 알림', '기타'],
} as const satisfies Field
const bankCheck = {
  key: 'bankCheck',
  label: '은행 확인 상태',
  choices: ['미요청', '확인 요청함', '회신 받음'],
} as const satisfies Field

export const questionnaireTransactionFields = [checkChannel, bankCheck] as const

export const earlierFields = [
  agency,
  reportDate,
  reportNumber,
  stoppedAt,
  checkedAt,
  checkChannel,
  bankCheck,
]

export const unauthorizedTransferDeclaration = '위 책임분담 대상 거래를 직접 실행하거나 승인한 사실이 없어요.'
const authorizationConfirmation = field('unauthorizedTransferConfirmed', unauthorizedTransferDeclaration, { checkbox: true })
export const questionnaireAnswers = { YES: '예', NO: '아니오', OTHER: '기타', NA: '해당없음' } as const
export type QuestionnaireAnswer = keyof typeof questionnaireAnswers
const otherAnswers = ['YES', 'NO', 'OTHER'] as const

const questionDefinitions = [
  { key: 'smishingLink', row: '01', options: otherAnswers,
    label: '본 사고와 관련하여 스미싱(가짜 청첩장, 부고장, 택배, 대출안내 등) 문자 또는 카카오톡 메시지를 통하여 악성 앱 주소 등이 포함된 링크(URL)를 클릭한 사실이 있습니까?' },
  { key: 'untrustedApp', row: '02', options: otherAnswers,
    label: '본 사고와 관련하여 출처를 알 수 없는 악성 앱(원격조정 앱 포함)이 설치되어 실행되었습니까?',
    hint: '구글 스토어·앱 스토어 외에 스미싱 문자나 카카오톡 메시지의 링크를 통해 악성 앱을 다운로드하거나 설치를 허용한 경우를 포함해요.' },
  { key: 'idLossReport', row: '03', options: ['YES', 'NO', 'NA'],
    label: '본 사고 이전에 신분증을 분실한 경우, 해당기관 앞 신분증 분실신고를 즉시 실행하셨습니까?' },
  { key: 'storedIdCopy', row: '04', options: otherAnswers,
    label: '본 사고 이전에 신분증 사본(사진, 파일)을 휴대전화, PC, 클라우드 등에 저장하여 보관하고 있었습니까?' },
  { key: 'storedAccountCredentials', row: '05', options: otherAnswers,
    label: '본 사고 이전에 계좌번호와 계좌용 비밀번호를 휴대전화, PC, 클라우드 등에 저장(메모)하고 있었습니까?' },
  { key: 'screenLock', row: '06', options: otherAnswers,
    label: '본 사고 이전에 휴대전화 잠금방식이 설정되어 있었습니까?',
    hint: '패턴, 핀, 비밀번호, 지문·얼굴인식 등이 포함돼요.' },
] as const

export type QuestionnaireKey = typeof questionDefinitions[number]['key']
export type QuestionnaireDetailKey = `${QuestionnaireKey}Other` | 'incidentNotes'
export const questionnaireNotes: Field & { key: 'incidentNotes' } = {
  key: 'incidentNotes', label: '본 사고 관련 개인정보 유출로 의심되는 정황, 특이사항 등 기타 참고사항이 있는 경우 기재하여 주세요.',
  type: 'textarea', optional: true, hint: '비밀번호와 인증번호는 입력하지 마세요.',
}
export const questionnaireQuestions = questionDefinitions.map((definition, index) => {
  const options: readonly QuestionnaireAnswer[] = definition.options
  return {
    ...definition,
    options,
    field: {
      key: definition.key, label: definition.label, choices: options.map((choice) => questionnaireAnswers[choice]),
      hint: 'hint' in definition ? definition.hint : undefined,
    } satisfies Field,
    other: options.includes('OTHER') ? {
      key: `${definition.key}Other` as const, label: `${index + 1}번 기타 내용`, optional: true,
    } satisfies Field : undefined,
  }
})

export function questionnairePayload(getAnswer: (key: QuestionnaireKey) => QuestionnaireAnswer | undefined,
                                     getDetail: (key: QuestionnaireDetailKey) => string | undefined) {
  const result: Record<string, string> = {}
  for (const { key, other, options } of questionnaireQuestions) {
    const answer = getAnswer(key)
    if (!answer || !options.includes(answer)) continue
    result[key] = answer
    if (answer === 'OTHER' && other) {
      const detail = getDetail(other.key)?.trim()
      if (detail) result[other.key] = detail
    }
  }
  const notes = getDetail(questionnaireNotes.key)?.trim()
  if (notes) result[questionnaireNotes.key] = notes
  return result
}

export const documentKeys: DocumentKey[] = ['id', 'refund', 'compensation', 'questionnaire', 'police']

export const documentDescriptions: Record<DocumentKey, string> = {
  id: '필수 · 파일로 한 번만 첨부',
  refund: '필수 · 작성 후 서명',
  compensation: '자율배상 필수 · 작성 후 서명',
  questionnaire: '자율배상 필수 · 질문에 답변',
  police: '필수 · 경찰 발급 서류 첨부',
}

export const applicantFormValues = ({ birthDate, phone, email, telephone, address }: ApplicationApplicant, demo = true) => ({
  birth: birthDate || (demo ? '1993-04-12' : ''),
  mobile: phone,
  email,
  telephone,
  address,
})

export const checkAnswers = { YES: '예', NO: '아니오', UNKNOWN: '모름', NA: '잃어버린 적 없음' } as const

export function checkAnswerChoices(item: ApiCheckItem) {
  let options = item.answerOptions
  if (typeof options === 'string') {
    try { options = JSON.parse(options) as string[] } catch { options = null }
  }
  const codes = Array.isArray(options) ? options : ['YES', 'NO', 'UNKNOWN']
  return codes.filter((code): code is keyof typeof checkAnswers =>
    Object.prototype.hasOwnProperty.call(checkAnswers, code)).map((code) => checkAnswers[code])
}

export function formModel(draft: Draft, applicant: ApplicationApplicant) {
  const doc = draft.documents
  const today = koreaToday()
  const selected = selectedTransactions(draft)
  const rawAwareness = doc.values.incident ?? doc.earlier.incident ?? draft.incident
  const awarenessDate = rawAwareness.slice(0, 10)
  const legacyTime = rawAwareness.match(/[T ](\d{2}:\d{2})(?::.*)?$/)?.[1] ?? ''
  const selection = draft.refundAccountSelection
  const refundFields: Record<string, string> | undefined = selection && {
    refundBank: selection.account?.financialInstitution.trim() ?? (selection.kind === 'history' ? selection.entry.financialInstitution : ''),
    refundAccount: selection.account?.accountInfo.trim() ?? '',
    refundOwner: selection.account?.holderName.trim() ?? '',
  }
  const asset = field('asset', '자산종류', {
    suggestions: ['원화', '가상자산'],
    readOnly: Boolean(draft.remote),
    hint: '가상자산을 입력하면 금액 대신 종류와 수량을 기재할 수 있어요.',
  })
  const defaults: Record<string, string> = {
    debitBank: draft.debitAccount ? '우리은행' : '',
    debitAccount: draft.debitAccount,
    asset: selected.length ? '원화' : '',
    refundBank: draft.refundAccount ? '우리은행' : '',
    refundAccount: draft.refundAccount,
    addressee: draft.debitAccount ? '우리은행' : '',
    occurrenceDate: draft.occurrenceDate,
    story: draft.story,
    notes: draft.notes,
    ...doc.earlier,
    ...applicantFormValues(applicant, !draft.remote),
    incident: awarenessDate,
    incidentTime: legacyTime,
  }
  for (const item of draft.remote?.checkItems ?? []) {
    if (item.answerType === 'CHECKBOX') defaults[item.itemCode] = '아니오'
  }
  const isOwnAccount = (number: string, bank: string) => bank.trim() === '우리은행' &&
    (draft.remote ? [draft.debitAccount, draft.refundAccount].includes(number) && Boolean(number)
      : demandAccounts.some((account) => account.number.replace(/-/g, '') === number.replace(/[\s-]/g, '')))
  const customerNameFields = new Set(['name'])
  if (isOwnAccount(doc.values.debitAccount ?? defaults.debitAccount, doc.values.debitBank ?? defaults.debitBank)) {
    customerNameFields.add('debitOwner')
  }
  if (!refundFields && isOwnAccount(doc.values.refundAccount ?? defaults.refundAccount, doc.values.refundBank ?? defaults.refundBank)) {
    customerNameFields.add('refundOwner')
  }
  const transactionFields = selected.map((entry, index) => {
    const prefix = `transaction.${entry.date}T${entry.time ?? ''}.`
    const timestamp = `${entry.date}T${entry.time ?? ''}`
    const recordedAt = validApplicationDate(timestamp, undefined, entry.date) ? timestamp : entry.date
    const entered = (doc.values[prefix + 'sentAt'] ?? recordedAt).trim()
    const sentAt = field(prefix + 'sentAt', '송금·이체·이전일시', {
      type: 'datetime-local',
      confirmTime: true,
      allowDateOnly: true,
      validateOnSave: true,
      readOnly: Boolean(draft.remote),
      error: entered.length === 10 && validApplicationDate(entered, undefined, today)
        ? '거래내역에서 이체 시각을 확인해 주세요.'
        : undefined,
    })
    const amount = field(prefix + 'amount', '송금·이체·이전 금액 (원)', { type: 'amount', readOnly: Boolean(draft.remote) })
    const receiver = `recipient.${entry.recipient.bank}.${entry.recipient.account}.`
    const bank = field(receiver + 'bank', '받는 금융회사등')
    const account = field(receiver + 'account', '받는 계좌번호 또는 계정정보', {
      hint: `확인된 계좌 정보 ${entry.recipient.account}`,
    })
    const owner = field(receiver + 'owner', '받는 계좌 명의인', { optional: true })
    const incomingAt = field(prefix + 'incomingAt', '입금·이전일시', {
      type: 'datetime-local',
      optional: true,
    })
    const incomingAmount = field(prefix + 'incomingAmount', '입금·이전 금액 (원)', {
      type: 'amount',
      optional: true,
    })
    defaults[sentAt.key] = recordedAt
    defaults[amount.key] = String(entry.amount)
    defaults[bank.key] = entry.recipient.bank
    return {
      count: index + 1,
      amount,
      sentAt,
      bank,
      account,
      owner,
      incomingAt,
      incomingAmount,
      sentAsset: field(prefix + 'sentAsset', '가상자산의 종류 및 수량', {
        hint: '가상자산 이름과 수량을 함께 입력해 주세요.',
      }),
      incomingAsset: field(prefix + 'incomingAsset', '가상자산의 종류 및 수량', { optional: true }),
    }
  })
  const value = (item: Field) => {
    if (item.bank) return ''
    if (refundFields && Object.prototype.hasOwnProperty.call(refundFields, item.key)) return refundFields[item.key]
    if (customerNameFields.has(item.key)) return applicant.name
    if (item.key === 'incident') return awarenessDate
    if (draft.remote && item.readOnly) return defaults[item.key] ?? ''
    return doc.values[item.key] ?? defaults[item.key] ?? ''
  }
  const occurrence = value(occurrenceField)
  const reportMin = validApplicationDate(occurrence, undefined, today) ? occurrence.slice(0, 10) : undefined
  const reported = value(reportDate).trim()
  const compensationReportDate: Field = {
    ...reportDate,
    minDate: reportMin,
    hint: '사고 발생일 이전 날짜는 선택할 수 없습니다.',
    error: reported && (reported.length !== 10 || !validApplicationDate(reported, reportMin, today))
      ? '사고 발생일 이후의 신고일을 다시 선택해 주세요.'
      : undefined,
    validateOnSave: true,
  }
  const awarenessMin = earliestAwarenessDate(occurrence, selected, today)
  const noticeIssue = awarenessDateIssue(awarenessDate, awarenessMin)
  const incidentField = field('incident', awarenessDateLabel, {
    type: 'date',
    minDate: awarenessMin,
    hint: awarenessDateHelp,
    error: noticeIssue,
  })
  const compensationIssue = compensationDateIssue(occurrence, awarenessDate, today)
  // The WithWon compensation form asks for the date and time the transfer was noticed.
  const compensationTimeIssue = validAwarenessTime(value(incidentTimeField)) ? '' : awarenessTimeRequired
  const isVirtualAsset = value(asset).trim() === '가상자산'
  const totalAmount = transactionFields.reduce((sum, entry) => sum + Number(value(entry.amount)), 0)
  defaults.total = totalAmount > 0 ? String(totalAmount) : ''

  const sourceAccount: FormSection = {
    title: '신청내용 · 피해자 계좌의 송금·이체·이전내역',
    fields: [
      field('debitBank', '금융회사등'),
      field('debitBranch', '개설점포', { optional: true }),
      asset,
      { ...debitAccount, label: '계좌번호 또는 계정정보' },
      field('debitOwner', '명의인', { readOnly: customerNameFields.has('debitOwner') }),
      ...transactionFields.flatMap(({ count, sentAt, amount, sentAsset }) => {
        const transferredAmount = isVirtualAsset ? sentAsset : { ...amount, label: '금액 (원)' }
        const suffix = transactionFields.length > 1 ? ` · 거래 ${count}` : ''
        return [
          { ...sentAt, label: sentAt.label + suffix },
          { ...transferredAmount, label: transferredAmount.label + suffix },
        ]
      }),
    ],
  }
  const policeReport = [agency, reportDate, reportNumber]
  const reliefState = field('reliefState', '피해구제 상태', {
    choices: ['미신청', '진행 중', '종결', '확인 중'],
  })

  const sections: Record<FormKey, FormSection[]> = {
    refund: [
      {
        title: '접수',
        note: '접수번호와 접수일자는 금융회사에서 기재해요.',
        fields: [
          field('receiptNumber', '접수번호', { bank: true }),
          field('receiptDate', '접수일자', { bank: true }),
        ],
      },
      {
        title: '피해자',
        fields: [
          name,
          birth,
          field('address', '주소', { type: 'textarea' }),
          field('telephone', '전화번호', { type: 'tel', optional: true }),
          mobile,
          email,
        ],
      },
      sourceAccount,
      ...transactionFields.map(
        ({ count, bank, account, owner, incomingAt, incomingAmount, incomingAsset }) => ({
          title: `사기이용계좌등 입금·이전내역${transactionFields.length > 1 ? ` · 거래 ${count}` : ''}`,
          fields: [
            { ...bank, label: '금융회사등' },
            { ...account, label: '계좌번호 또는 계정정보' },
            { ...owner, label: '명의인' },
            incomingAt,
            isVirtualAsset ? incomingAsset : { ...incomingAmount, label: '금액 (원)' },
          ],
        }),
      ),
      {
        title: '피해환급자산 입금·이전 계좌등',
        fields: [
          field('refundBank', '금융회사등', { readOnly: Boolean(refundFields) }),
          field('refundAccount', '계좌번호 또는 계정정보', { readOnly: Boolean(refundFields) }),
          field('refundOwner', '명의인', { readOnly: Boolean(refundFields) || customerNameFields.has('refundOwner') }),
        ],
      },
      {
        title: '피해구제 신청사유',
        note: refundFalseApplicationNotice,
        fields: [
          { ...story, label: '피해구제 신청사유' },
          occurrenceField,
          incidentField,
          ...policeReport.map((item) => ({ ...item, optional: true })),
          notes,
        ],
      },
      {
        title: '신청 확인',
        note: refundDeclaration,
        fields: [field('addressee', '제출할 금융회사등')],
      },
    ],
    compensation: [
      { title: '신청인', fields: [name, birth, mobile, email] },
      {
        title: '피해 거래',
        fields: [
          { ...debitAccount, readOnly: Boolean(draft.remote) },
          total,
          { ...occurrenceField, minDate: compensationStartDate },
          incidentField,
          { ...incidentTimeField, error: compensationTimeIssue },
          stoppedAt,
        ],
      },
      ...transactionFields.map(({ count, sentAt, amount, bank, account, owner }) => ({
        title: `피해 거래 ${count}`,
        fields: [sentAt, amount, bank, account, owner],
      })),
      ...(!draft.remote ? [{
        title: '신고 및 피해구제 접수',
        fields: [
          agency,
          compensationReportDate,
          reportNumber,
          reliefState,
          field('reliefBank', '피해구제 신청 은행', { optional: true }),
          field('reliefAppliedAt', '기존 피해구제 신청일', { type: 'date', optional: true }),
          field('priorReceipt', '기존 신청에서 안내받은 접수번호', { optional: true }),
        ],
      }] : []),
      { title: '사고 경위', fields: [story, notes] },
      { title: '신청 확인', fields: [authorizationConfirmation] },
    ],
    questionnaire: [
      ...(draft.remote ? [
        { title: '사고 관련 질문', fields: draft.remote.checkItems.filter((item) => item.answerType !== 'CHECKBOX')
          .map((item) => field(item.itemCode, item.question, { choices: checkAnswerChoices(item), optional: !item.required })) },
        { title: '해당하는 상황을 모두 선택해 주세요', fields: draft.remote.checkItems.filter((item) => item.answerType === 'CHECKBOX' && item.itemCode.startsWith('EX_'))
          .map((item) => field(item.itemCode, item.question, { checkbox: true, optional: true })) },
        { title: '상대에게 제공한 정보를 모두 선택해 주세요', fields: draft.remote.checkItems.filter((item) => item.answerType === 'CHECKBOX' && item.itemCode.startsWith('FT_'))
          .map((item) => field(item.itemCode, item.question, { checkbox: true, optional: true })) },
      ] : [
      {
        title: '거래 확인 내역',
        fields: [
          name,
          checkedAt,
          checkChannel,
          ...(value(checkChannel) === '기타' ? [field('otherChannel', '기타 확인 경로')] : []),
          bankCheck,
          ...(value(bankCheck) === '회신 받음'
            ? [
                field('bankReplyDate', '은행 회신일', { type: 'date', optional: true }),
                field('bankReplyNumber', '은행에서 안내받은 접수번호', { optional: true }),
                field('bankReply', '은행 회신 내용', { type: 'textarea', optional: true }),
              ]
            : []),
        ],
      },
      { title: '사고 관련 확인 사항', fields: [
        ...questionnaireQuestions.flatMap(({ field: item, other }) =>
          other && value(item) === questionnaireAnswers.OTHER ? [item, other] : [item]),
        questionnaireNotes,
      ] },

      ]),
    ],
  }

  function invalid(item: Field) {
    if (item.bank) return false
    const entered = value(item).trim()
    if (!entered) return !item.optional
    if (item.key === authorizationConfirmation.key) return entered !== '예'
    if (item.type === 'amount')
      return !/^\d+$/.test(entered) || !Number.isSafeInteger(Number(entered)) || Number(entered) <= 0
    if (item.type === 'email') return !validContactEmail(entered)
    if (item.type === 'time') return !validAwarenessTime(entered)
    if (item.type === 'date' || item.type === 'datetime-local')
      return Boolean(item.error) || !validApplicationDate(entered, item.minDate, today)
    return item.choices ? !item.choices.includes(entered) : false
  }

  function snapshot(key: FormKey): SnapshotSection[] {
    const snapshotSections: SnapshotSection[] = sections[key].map(({ title, fields, note }) => ({
      title,
      note,
      items: fields.map((item) => ({
        label: item.label,
        value: item.bank
          ? '은행 기재'
          : item.type === 'datetime-local'
            ? value(item).replace('T', ' ').trim()
            : value(item).trim(),
      })),
    }))
    return key === 'refund' ? [...snapshotSections, refundRequirements] : snapshotSections
  }

  const questionnaireVersion = JSON.stringify(snapshot('questionnaire'))
  const missing = (key: FormKey) => sections[key].flatMap(({ fields }) => fields.filter(invalid))
  const missingRequired = (key: FormKey) => sections[key]
    .flatMap(({ fields }) => fields.filter((item) =>
      isRequiredInput(item) && (item.validateOnSave ? invalid(item) : !value(item).trim()),
    ))
  const ready = (key: FormKey) =>
    !missing(key).length && (key === 'questionnaire' || selected.length > 0)
  const questionnaireReady =
    ready('questionnaire') && doc.questionnaireConfirmed === questionnaireVersion

  const attachments = requiredAttachmentKeys.flatMap((key) => {
    const file = doc.attachments[key]
    return file ? [{ title: documentNames[key], file }] : []
  })

  function packet(procedure: Procedure): PackageSnapshot {
    const keys: FormKey[] = procedure === 'refund' ? ['refund'] : ['compensation', 'questionnaire']
    return {
      forms: keys.map((key) => ({ title: documentNames[key], sections: snapshot(key) })),
      attachments,
      supplements: doc.supplements[procedure] ?? {},
      ...(procedure === 'compensation' && { unauthorizedTransferConfirmed: value(authorizationConfirmation) === '예' }),
    }
  }

  function canSubmit(procedure: Procedure) {
    return (
      draft.privacyConsent &&
      ready(procedure) &&
      requiredAttachmentKeys.every((key) => doc.attachments[key]) &&
      (procedure === 'refund' || (!compensationIssue && questionnaireReady)) &&
      Object.values(doc.supplements[procedure] ?? {}).every(Boolean)
    )
  }

  function shared(item: Field) {
    return (Object.keys(sections) as FormKey[]).filter((key) =>
      sections[key].some(({ fields }) => fields.some(({ key }) => key === item.key)),
    )
  }

  return {
    sections,
    value,
    defaults,
    invalid,
    snapshot,
    questionnaireVersion,
    questionnaireReady,
    missingRequired,
    ready,
    awarenessDate,
    noticeIssue,
    compensationIssue,
    compensationTimeIssue,
    selected,
    totalAmount,
    canSubmit,
    packet,
    shared,
  }
}

export type FormModel = ReturnType<typeof formModel>

export const requiredConsents = {
  refund: [
    '피해구제를 위한 개인정보 수집·이용에 동의해요.',
    '피해구제 처리에 필요한 범위의 관계기관 정보 제공에 동의해요.',
  ],
  compensation: [
    '사고 조사와 책임분담 심사를 위한 개인(신용)정보 수집·이용에 동의해요.',
    '사고 조사와 책임분담 처리에 필요한 범위의 정보 제공에 동의해요.',
  ],
} satisfies Record<Procedure, string[]>

export const testDate = new Intl.DateTimeFormat('ko-KR', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Asia/Seoul',
})
