import { useEffect, useState, type ReactNode } from 'react'
import {
  selectedTransactions,
  transactions,
  won,
  type Draft,
  type RefundAccountSelection,
  type SaveApplicationDraft,
} from '@/application'
import type { ApplicationApplicant } from '@/customerProfile'
import type { ApiAccount, ApplicationConfig, CustomerApi, RefundAccountDetails, RefundAccountHistoryEntry } from '@/customerApi'
import type { Procedure } from '@/application'
import { useNavigation } from '@/navigation'
import { demandAccounts, type DemoAccount } from '@/screens/bank/demoAccounts'
import { ApplicationPrivacyConsentScreen } from './ApplicationPrivacyConsentScreen'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'
import { DocumentSubmissionFlow } from './DocumentSubmissionFlow'
import { EvidenceApplicationFlow } from './EvidenceApplicationFlow'
import { evidenceTotalSteps, evidenceUploadStep } from './evidenceApplication'
import { FieldInput } from './DocumentForm'
import { ApplicationDatePicker } from './ApplicationDatePicker'
import {
  awarenessDateHelp,
  awarenessDateIssue,
  awarenessDateLabel,
  compensationDateIssue,
  earliestAwarenessDate,
  validApplicationDate,
} from './applicationDates'
import { applicantFormValues, earlierFields, type SubmitApplication, type TestPackages } from './submissionDocuments'

type ApplyScreenProps = {
  draft: Draft
  update: (value: Partial<Draft>) => void
  save: SaveApplicationDraft
  submitApplication: SubmitApplication
  submitted: TestPackages
  applicant: ApplicationApplicant
  accounts?: ApiAccount[]
  config?: ApplicationConfig
  onConsent?: () => void
  busy?: boolean
  api?: CustomerApi
}

const titles = [
  '피해금이 빠져나간 계좌를 선택해 주세요',
  '피해 거래를 선택해 주세요',
  '사기이용계좌와 피해자 정보를 확인해 주세요',
  '피해 경위를 작성해 주세요',
  '환급받을 계좌를 입력하거나 선택해 주세요',
]

const panel = 'rounded-xl bg-[#f4f5f7] p-4'
const sectionTitle = 'text-[17px] leading-[1.55] font-semibold break-keep'
const description = 'text-sm leading-relaxed break-keep text-[#545d65]'
const focus =
  'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0]'
const field =
  'mt-2 block min-h-11 w-full min-w-0 rounded-[10px] border border-[#d9dee4] bg-white px-3 py-2.5 text-base font-normal focus:border-[#2086e7] focus:outline-2 focus:outline-[#2086e7]'
const choiceCard =
  'flex items-center gap-3 rounded-[10px] border-2 border-[#d9dee4] bg-white px-3.5 py-3 has-checked:border-[#2086e7] has-checked:bg-[#edf5fd]'
const refundAccounts = demandAccounts.filter((account) => !account.status)
const emptyRefundAccount: RefundAccountDetails = { financialInstitution: '', accountInfo: '', holderName: '' }
const refundInputs = [
  { key: 'financialInstitution', label: '금융기관', placeholder: '은행 이름', maxLength: 80 },
  { key: 'accountInfo', label: '계좌번호', placeholder: '숫자와 하이픈 입력', maxLength: 40 },
  { key: 'holderName', label: '예금주', placeholder: '예금주 이름', maxLength: 80 },
] as const

function Choice({
  name,
  label,
  children,
  checked,
  multiple,
  disabled,
  onChange,
}: {
  name: string
  label: string
  children: ReactNode
  checked: boolean
  multiple?: boolean
  disabled?: boolean
  onChange: () => void
}) {
  return (
    <label className={`${choiceCard} min-h-16 has-disabled:opacity-65`}>
      <span className="min-w-0 flex-1">
        <span className="block text-base font-semibold">{label}</span>
        <span className={`mt-1 block ${description}`}>{children}</span>
      </span>
      <input
        type={multiple ? 'checkbox' : 'radio'}
        name={name}
        checked={checked}
        disabled={disabled}
        onChange={onChange}
        className={`size-5 shrink-0 accent-[#1975ce] ${focus}`}
      />
    </label>
  )
}

function DetailList({ items }: { items: readonly (readonly [string, ReactNode])[] }) {
  return (
    <dl className="space-y-3 text-sm">
      {items.map(([label, value]) => (
        <div key={label} className="flex items-baseline justify-between gap-3">
          <dt className="shrink-0 text-[#545d65]">{label}</dt>
          <dd className="min-w-0 text-right font-semibold [overflow-wrap:anywhere]">{value}</dd>
        </div>
      ))}
    </dl>
  )
}

export function ApplyScreen({
  draft,
  update,
  save,
  submitApplication,
  submitted,
  applicant,
  accounts,
  config,
  onConsent,
  busy,
  api,
}: ApplyScreenProps) {
  const { back, setModal } = useNavigation()
  const [history, setHistory] = useState<RefundAccountHistoryEntry[]>()
  const [historyError, setHistoryError] = useState(false)
  const [historyAttempt, setHistoryAttempt] = useState(0)
  const { step } = draft
  const totalSteps = api && (draft.evidenceIntake ?? !draft.remote) ? evidenceTotalSteps : undefined
  useEffect(() => {
    if (!api || step !== 7 || draft.evidenceIntake) return
    const controller = new AbortController()
    setHistory(undefined)
    setHistoryError(false)
    api.refundAccountHistory(controller.signal).then((entries) => {
      if (!controller.signal.aborted) setHistory(entries)
    }).catch(() => {
      if (!controller.signal.aborted) setHistoryError(true)
    })
    return () => controller.abort()
  }, [api, step, historyAttempt, draft.evidenceIntake])
  const selected = selectedTransactions(draft)
  const total = selected.reduce((sum, entry) => sum + entry.amount, 0)
  const serverAccounts: DemoAccount[] | undefined = accounts?.map(({ accountNumber, balance }) => ({
    number: accountNumber, balance, title: '우리은행 계좌',
  }))
  const payoutAccounts = serverAccounts ?? refundAccounts
  const debitAccounts = serverAccounts ?? demandAccounts
  const entries = (draft.remote?.transactions ?? transactions)
    .map((entry, index) => ({ entry, index: entry.id ?? index }))
    .filter(({ entry }) => entry.account === draft.debitAccount)
  const recipients = [...new Set(selected.map((entry) => entry.recipient))]
  const debitAccount = debitAccounts.find(({ number }) => number === draft.debitAccount)
  const refundAccount = payoutAccounts.find(({ number }) => number === draft.refundAccount)
  const refundSelection = draft.refundAccountSelection
  const manualAccount = refundSelection?.kind === 'manual' ? refundSelection.account : undefined
  const validAccountNumber = /^\d+(?:[ -]\d+)*$/.test(manualAccount?.accountInfo.trim() ?? '')
  const refundReady = refundSelection?.kind === 'history'
    ? Boolean(api)
    : manualAccount ? Boolean(manualAccount.financialInstitution.trim() && validAccountNumber && manualAccount.holderName.trim())
      : Boolean(refundAccount)
  const historyEntries = refundSelection?.kind === 'history' && !history?.some(
    ({ sourceVersionId }) => sourceVersionId === refundSelection.entry.sourceVersionId,
  ) ? [refundSelection.entry, ...(history ?? [])] : history ?? []
  const { documents } = draft
  const applicantDefaults = applicantFormValues(applicant, !draft.remote)
  const applicantValue = (key: keyof typeof applicantDefaults) =>
    (documents.values[key] ?? applicantDefaults[key]) || '미등록'
  const victimDetails = [
    ['이름', applicant.name],
    ['생년월일', applicantValue('birth')],
    ['휴대폰번호', applicantValue('mobile')],
    ['이메일', applicantValue('email')],
    ['집전화번호', applicantValue('telephone')],
    ['집주소', applicantValue('address')],
  ] as const
  const occurrenceDate = documents.values.occurrenceDate ?? documents.earlier.occurrenceDate ?? draft.occurrenceDate
  const incident = (documents.values.incident ?? documents.earlier.incident ?? draft.incident).slice(0, 10)
  const awarenessMin = earliestAwarenessDate(occurrenceDate, selected)
  const awarenessIssue = awarenessDateIssue(incident, awarenessMin)
  const story = documents.values.story ?? draft.story
  const hasIncident = validApplicationDate(occurrenceDate) && validApplicationDate(incident, awarenessMin) && Boolean(story.trim())
  const compensationIssue = compensationDateIssue(occurrenceDate, incident)
  const stageReady = [
    !!debitAccount,
    selected.length > 0,
    recipients.length > 0 && draft.victimConfirmed,
    hasIncident,
    refundReady,
  ][step - 3]

  function chooseRefundAccount(number: string, selection?: RefundAccountSelection) {
    const values = { ...draft.documents.values }
    const earlier = { ...draft.documents.earlier }
    for (const key of ['refundBank', 'refundAccount', 'refundOwner']) {
      delete values[key]
      delete earlier[key]
    }
    update({ refundAccount: number, refundAccountSelection: selection, documents: { ...draft.documents, values, earlier } })
  }

  function updateEarlier(key: string, value: string) {
    if (key === 'incident' && value === incident) return
    const values = { ...documents.values }
    delete values[key]
    if (key === 'incident') values.incidentTime = ''
    update({
      documents: {
        ...documents,
        values,
        earlier: { ...documents.earlier, [key]: value },
      },
      ...(key === 'occurrenceDate' || key === 'incident' || key === 'story' || key === 'notes' ? { [key]: value } : {}),
    })
  }

  function renderStep() {
    switch (step) {
      case 3:
        return (
          <fieldset className="space-y-2.5">
            <legend className={`mb-4 ${sectionTitle}`}>내 출금계좌</legend>
            {debitAccounts.map(({ title, number, status }) => (
              <Choice
                key={number}
                name="debit-account"
                label={title}
                checked={draft.debitAccount === number}
                onChange={() => {
                  if (draft.debitAccount !== number) update({ debitAccount: number, transactions: [], victimConfirmed: false,
                    extractedApplication: undefined, evidenceSourceKey: undefined, evidenceTransferConfirmed: undefined })
                }}
              >
                우리은행 {number}
                {status && ` · ${status}`}
              </Choice>
            ))}
          </fieldset>
        )
      case 4:
        return (
          <div className="space-y-4">
            <fieldset className="space-y-2.5">
              <legend className={`mb-1 ${sectionTitle}`}>
                {debitAccount?.title ?? '피해 출금계좌'}
              </legend>
              <p className={`mb-4 ${description}`}>
                같은 피해에 해당하는 이체 내역을 모두 선택해 주세요.
              </p>
              {entries.map(({ entry, index }) => (
                <Choice
                  key={index}
                  name="transaction"
                  label={won(entry.amount)}
                  multiple
                  disabled={entry.disabled}
                  checked={draft.transactions.includes(index)}
                  onChange={() =>
                    update({
                      extractedApplication: undefined,
                      evidenceSourceKey: undefined,
                      evidenceTransferConfirmed: undefined,
                      victimConfirmed: false,
                      transactions: draft.transactions.includes(index)
                        ? draft.transactions.filter((value) => value !== index)
                        : [...draft.transactions, index],
                    })
                  }
                >
                  {entry.date.replace(/-/g, '.')} {entry.time} · 계좌이체
                  {entry.disabled && <span className="block">다른 신청에 포함된 거래예요.</span>}
                </Choice>
              ))}
              {entries.length === 0 && (
                <p className={`${panel} ${description}`}>
                  조회된 거래가 없어요. 이전 화면에서 출금계좌를 다시 선택해 주세요.
                </p>
              )}
            </fieldset>
            <div className={panel} aria-live="polite">
              <DetailList
                items={[
                  [
                    `선택한 거래 ${selected.length}건`,
                    <span className="text-[#0871da]">{won(total)}</span>,
                  ],
                ]}
              />
            </div>
          </div>
        )
      case 5:
        return (
          <div className="space-y-5">
            <section aria-labelledby="recipient-heading" className="space-y-2">
              <h3 id="recipient-heading" className={sectionTitle}>사기이용계좌 정보</h3>
              <p className={description}>선택한 피해금이 입금된 상대 계좌예요.</p>
              {recipients.map(({ bank, account }) => (
                <div key={account} className={panel}>
                  <DetailList
                    items={[
                      ['상대 금융회사', bank],
                      ['계좌번호', account],
                    ]}
                  />
                </div>
              ))}
            </section>
            <section aria-labelledby="victim-heading" className="space-y-2">
              <h3 id="victim-heading" className={sectionTitle}>피해자 정보</h3>
              <p className={description}>신청서에 들어갈 정보예요. 등록된 정보를 확인해 주세요.</p>
              <div className={panel}>
                <DetailList items={victimDetails} />
              </div>
              <label className={`${choiceCard} min-h-13`}>
                <input
                  type="checkbox"
                  checked={Boolean(draft.victimConfirmed)}
                  onChange={(event) => update({ victimConfirmed: event.target.checked })}
                  className={`size-5 shrink-0 accent-[#1975ce] ${focus}`}
                />
                <span className="text-sm font-semibold break-keep">위 피해자 정보가 맞아요</span>
              </label>
            </section>
          </div>
        )
      case 6:
        return (
          <div className="space-y-6">
            <div className={sectionTitle}>
              <p>사고 발생일 · 필수</p>
              <ApplicationDatePicker
                label="사고 발생일"
                required
                className={field}
                value={occurrenceDate}
                onChange={(value) => updateEarlier('occurrenceDate', value)}
              />
            </div>
            <div className={sectionTitle}>
              <p>{awarenessDateLabel} · 필수</p>
              <ApplicationDatePicker
                label={awarenessDateLabel}
                required
                className={field}
                min={awarenessMin}
                value={incident}
                onChange={(value) => updateEarlier('incident', value)}
              />
              <p className={`mt-2 font-normal ${description}`}>{awarenessDateHelp}</p>
              {awarenessIssue && <p role="alert" className="mt-2 text-sm break-keep text-[#a23a19]">{awarenessIssue}</p>}
            </div>
            {compensationIssue && <p role="status" className="text-sm break-keep text-[#a23a19]">{compensationIssue}</p>}
            <label className={`block ${sectionTitle}`}>
              피해 경위 · 필수
              <textarea
                rows={5}
                required
                maxLength={2000}
                className={field}
                value={story}
                onChange={(event) => updateEarlier('story', event.target.value)}
                placeholder="어떤 연락을 받았고 거래를 어떻게 알게 됐는지 작성해 주세요."
              />
            </label>
            <label className={`block ${sectionTitle}`}>
              기타 참고사항 <span className="text-sm font-normal text-[#68727b]">(선택)</span>
              <textarea
                rows={3}
                maxLength={1000}
                className={field}
                value={documents.values.notes ?? draft.notes}
                onChange={(event) => updateEarlier('notes', event.target.value)}
              />
            </label>
            <details className={panel}>
              <summary className="cursor-pointer text-sm font-bold">신고 및 거래 확인 정보 (선택)</summary>
              <div className="mt-4 space-y-4">
                <p className={description}>입력한 내용은 신청서에 반영돼요. 서류 작성 화면에서도 입력할 수 있어요.</p>
                {earlierFields.map((item) => (
                  <FieldInput
                    key={item.key}
                    item={{ ...item, optional: true }}
                    value={documents.values[item.key] ?? documents.earlier[item.key] ?? ''}
                    onChange={(value) => updateEarlier(item.key, value)}
                  />
                ))}
              </div>
            </details>
          </div>
        )
      case 7:
        return (
          <fieldset className="space-y-2.5" disabled={busy}>
            <legend className={`mb-1 ${sectionTitle}`}>환급받을 계좌</legend>
            {payoutAccounts.length > 0 && <p className={description}>내 보유 계좌</p>}
            {payoutAccounts.map(({ title, number }) => (
              <Choice
                key={number}
                name="refund-account"
                label={title}
                checked={!refundSelection && draft.refundAccount === number}
                onChange={() => chooseRefundAccount(number)}
              >
                우리은행 {number}
              </Choice>
            ))}
            {api && (
              <div className="space-y-2.5">
                <p className={description}>이전 신청에서 사용한 계좌</p>
                {historyError && (
                  <div className={description} role="status">
                    이전 계좌를 불러오지 못했어요.{' '}
                    <button type="button" className="font-semibold text-[#126ac0] underline"
                      onClick={() => setHistoryAttempt((attempt) => attempt + 1)}>다시 시도</button>
                  </div>
                )}
                {!historyError && !history && <p className={description} role="status">이전 계좌를 불러오는 중이에요.</p>}
                {!historyError && history && historyEntries.length === 0 && <p className={description}>사용한 계좌가 없어요.</p>}
                {historyEntries.map((entry) => (
                  <Choice key={entry.sourceVersionId} name="refund-account" label={entry.financialInstitution}
                    checked={refundSelection?.kind === 'history' && refundSelection.entry.sourceVersionId === entry.sourceVersionId}
                    onChange={() => chooseRefundAccount('', { kind: 'history', entry })}>
                    {entry.maskedAccountNumber}
                  </Choice>
                ))}
              </div>
            )}
            <Choice name="refund-account" label="직접 입력" checked={Boolean(manualAccount)}
              onChange={() => chooseRefundAccount('', { kind: 'manual', account: { ...emptyRefundAccount } })}>
              다른 계좌로 환급받기
            </Choice>
            {manualAccount && (
              <div className={`${panel} space-y-3`}>
                {refundInputs.map(({ key, label, placeholder, maxLength }) => (
                  <label key={key} className="block text-sm font-semibold">
                    {label}
                    <input type="text" className={field} value={manualAccount[key]} placeholder={placeholder}
                      maxLength={maxLength} inputMode={key === 'accountInfo' ? 'tel' : undefined}
                      onChange={(event) => update({
                        refundAccountSelection: { kind: 'manual', account: { ...manualAccount, [key]: event.target.value } },
                      })} />
                  </label>
                ))}
                {!!manualAccount.accountInfo.trim() && !validAccountNumber && (
                  <p className="text-sm text-[#a72533]" role="status">계좌번호는 숫자와 하이픈 또는 공백으로 입력해 주세요.</p>
                )}
                {api && <p className={description}>제출하면 다음 신청에서 이 계좌를 다시 선택할 수 있어요.</p>}
              </div>
            )}
          </fieldset>
        )
    }
  }

  if (step === 2 || !draft.privacyConsent) {
    return (
      <ApplicationPrivacyConsentScreen
        accepted={draft.privacyConsent}
        config={config}
        busy={busy}
        totalSteps={totalSteps}
        onContinue={onConsent ?? (() => update({ privacyConsent: true, step: Math.max(3, step) }))}
      />
    )
  }

  if (api && draft.remote && draft.evidenceIntake && step >= evidenceUploadStep) {
    return <EvidenceApplicationFlow key={draft.remote.incidentId} draft={draft} applicant={applicant} api={api} update={update} save={save}
      onSubmit={submitApplication} busy={busy}
      consent={config?.consentForms.find(({ consentType }) => consentType === 'SUBMISSION')?.content} />
  }

  if (step >= 8) {
    return <DocumentSubmissionFlow draft={draft} applicant={applicant} update={update} save={save}
      submitted={submitted} onSubmit={submitApplication} busy={busy} api={api}
      submissionConsent={config?.consentForms.find(({ consentType }) => consentType === 'SUBMISSION')?.content} />
  }

  return (
    <ApplicationStepLayout
      step={step}
      totalSteps={totalSteps}
      title={titles[step - 3]}
      onBack={back}
      onExit={() => setModal('exit')}
      footer={
        <div className="grid grid-cols-[auto_minmax(0,1fr)] gap-2.5">
          <button
            type="button"
            className={`min-h-13 rounded-[14px] border border-[#cbd9e7] bg-white px-3.5 py-2 text-sm font-bold whitespace-nowrap text-[#345071] hover:bg-[#f4f8fe] ${focus}`}
            disabled={busy}
            onClick={() => save()}
          >
            임시 저장
          </button>
          <button
            type="button"
            className={applicationButton}
            disabled={busy || !stageReady}
            onClick={async () => {
              // 서류를 올리면 사전 점검이 바로 서버에 저장된 고른 거래와 비교한다. 제출 때까지 저장을 미루면 비교할 거래가 없어
              // 금액, 계좌 불일치 안내가 붙지 않으므로 서류 첨부 단계에 들어가기 전에 저장한다.
              if (api && draft.evidenceIntake && step + 1 === evidenceUploadStep && !await save(draft, false)) return
              if (step === 7 && refundSelection?.kind === 'history' && !refundSelection.account &&
                !await save(draft, false)) return
              update({ step: step + 1 })
            }}
          >
            {step === 7 ? '서류 준비하기' : '다음'}
          </button>
        </div>
      }
    >
      {renderStep()}
    </ApplicationStepLayout>
  )
}
