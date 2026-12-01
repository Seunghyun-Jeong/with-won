import { useState, type ReactNode } from 'react'
import {
  evidenceDocuments,
  selectedTransactions,
  transactions,
  won,
  type Draft,
} from '@/application'
import { useNavigation } from '@/navigation'
import { demandAccounts } from '@/screens/bank/demoAccounts'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'

type ApplyScreenProps = {
  draft: Draft
  update: (value: Partial<Draft>) => void
  save: () => void
  submitApplication: () => void
  chooseFile: (target: string) => void
  phone: string
}

const titles = [
  '피해금이 빠져나간 계좌를 선택해 주세요',
  '피해 거래를 선택해 주세요',
  '사기이용계좌를 확인해 주세요',
  '피해자 정보를 확인해 주세요',
  '피해 경위를 작성해 주세요',
  '환급받을 계좌를 선택해 주세요',
  '증빙서류를 첨부해 주세요',
  '신청 내용을 마지막으로 확인해 주세요',
  '전자서명하고 신청서를 제출해 주세요',
]

const panel = 'rounded-xl bg-[#f4f5f7] p-4'
const sectionTitle = 'text-[17px] leading-[1.55] font-semibold break-keep'
const description = 'text-sm leading-relaxed break-keep text-[#545d65]'
const focus =
  'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0]'
const field =
  'mt-2 block min-h-11 w-full min-w-0 rounded-[10px] border border-[#d9dee4] bg-white px-3 py-2.5 text-base font-normal focus:border-[#2086e7] focus:outline-2 focus:outline-[#2086e7]'
const action = `min-h-11 shrink-0 rounded-[10px] px-3 text-sm font-semibold text-[#0864ba] hover:bg-[#edf5fd] ${focus}`
const refundAccounts = demandAccounts.filter((account) => !account.status)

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
    <label className="flex min-h-16 items-center gap-3 rounded-[10px] border-2 border-transparent bg-[#f0f1f3] px-3.5 py-3 has-checked:border-[#2086e7] has-checked:bg-[#edf5fd] has-disabled:opacity-65">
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

function ReviewSection({
  title,
  edit,
  children,
}: {
  title: string
  edit?: () => void
  children: ReactNode
}) {
  return (
    <section className={panel}>
      <div className="mb-2 flex items-center justify-between gap-2">
        <h3 className={sectionTitle}>{title}</h3>
        {edit && (
          <button type="button" className={action} aria-label={`${title} 수정`} onClick={edit}>
            수정
          </button>
        )}
      </div>
      {children}
    </section>
  )
}

export function ApplyScreen({
  draft,
  update,
  save,
  submitApplication,
  chooseFile,
  phone,
}: ApplyScreenProps) {
  const { back, setModal } = useNavigation()
  const [editing, setEditing] = useState(false)
  const [agreed, setAgreed] = useState(false)
  const { step } = draft
  const selected = selectedTransactions(draft)
  const total = selected.reduce((sum, entry) => sum + entry.amount, 0)
  const entries = transactions
    .map((entry, index) => ({ entry, index }))
    .filter(({ entry }) => entry.account === draft.debitAccount)
  const recipients = [...new Set(selected.map((entry) => entry.recipient))]
  const debitAccount = demandAccounts.find(({ number }) => number === draft.debitAccount)
  const refundAccount = refundAccounts.find(({ number }) => number === draft.refundAccount)
  const applicant = [
    ['이름', '김다은'],
    ['생년월일', '1993. 04. 12.'],
    ['주소', '서울특별시 중구 소공로 51'],
    ['연락처', phone],
  ] as const
  const evidence = evidenceDocuments.filter(({ name }) => draft.files[name])
  const hasIncident = !!draft.incident && !!draft.story.trim()
  const hasRequiredEvidence = evidenceDocuments.every(
    ({ name, required }) => !required || draft.files[name],
  )
  const readyToSubmit =
    !!debitAccount && selected.length > 0 && hasIncident && !!refundAccount && hasRequiredEvidence
  const stageReady = [
    !!debitAccount,
    selected.length > 0,
    recipients.length > 0,
    true,
    hasIncident,
    !!refundAccount,
    hasRequiredEvidence,
    readyToSubmit,
    readyToSubmit && agreed,
  ][step - 2]

  function edit(next: number) {
    setEditing(true)
    update({ step: next })
  }

  function returnToReview() {
    setEditing(false)
    update({ step: 9 })
  }

  function advance() {
    if (step === 10) submitApplication()
    else if (editing && step >= 4) returnToReview()
    else update({ step: step + 1 })
  }

  function previous() {
    if (editing) returnToReview()
    else {
      setAgreed(false)
      back()
    }
  }

  function removeFile(name: string) {
    const files = { ...draft.files }
    delete files[name]
    update({ files })
  }

  function renderStep() {
    switch (step) {
      case 2:
        return (
          <fieldset className="space-y-2.5">
            <legend className={`mb-4 ${sectionTitle}`}>내 출금계좌</legend>
            {demandAccounts.map(({ title, number, status }) => (
              <Choice
                key={number}
                name="debit-account"
                label={title}
                checked={draft.debitAccount === number}
                onChange={() => update({ debitAccount: number, transactions: [] })}
              >
                우리은행 {number}
                {status && ` · ${status}`}
              </Choice>
            ))}
          </fieldset>
        )
      case 3:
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
      case 4:
        return (
          <div className="space-y-3">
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
          </div>
        )
      case 5:
        return (
          <div className="space-y-3">
            <p className={description}>신청서에 들어갈 정보예요. 등록된 정보를 확인해 주세요.</p>
            <div className={panel}>
              <DetailList items={applicant} />
            </div>
          </div>
        )
      case 6:
        return (
          <div className="space-y-6">
            <label className={`block ${sectionTitle}`}>
              최초 피해 인지 일시
              <input
                type="datetime-local"
                required
                className={field}
                value={draft.incident}
                onChange={(event) => update({ incident: event.target.value })}
              />
            </label>
            <label className={`block ${sectionTitle}`}>
              피해 경위
              <textarea
                rows={5}
                required
                maxLength={2000}
                className={field}
                value={draft.story}
                onChange={(event) => update({ story: event.target.value })}
                placeholder="어떤 연락을 받았고 어떤 경위로 이체했는지 작성해 주세요."
              />
            </label>
            <label className={`block ${sectionTitle}`}>
              기타 참고사항 <span className="text-sm font-normal text-[#68727b]">(선택)</span>
              <textarea
                rows={3}
                maxLength={1000}
                className={field}
                value={draft.notes}
                onChange={(event) => update({ notes: event.target.value })}
              />
            </label>
          </div>
        )
      case 7:
        return (
          <fieldset className="space-y-2.5">
            <legend className={`mb-1 ${sectionTitle}`}>내 입금계좌</legend>
            <p className={`mb-4 ${description}`}>피해환급금이 결정되면 선택한 계좌로 입금돼요.</p>
            {refundAccounts.map(({ title, number }) => (
              <Choice
                key={number}
                name="refund-account"
                label={title}
                checked={draft.refundAccount === number}
                onChange={() => update({ refundAccount: number })}
              >
                우리은행 {number}
              </Choice>
            ))}
          </fieldset>
        )
      case 8:
        return (
          <div className="space-y-3">
            <p className={description}>
              JPG·PNG는 10MB, PDF는 20MB까지 첨부할 수 있어요. 미리보기에는 파일 이름과 크기만
              저장돼요.
            </p>
            {evidenceDocuments.map(({ name, required }) => (
              <section key={name} className={panel}>
                <div className="flex flex-wrap items-center justify-between gap-x-2">
                  <div className="min-w-0">
                    <h3 className={sectionTitle}>{name}</h3>
                    <p className={description}>{required ? '필수' : '제출을 요청받은 경우'}</p>
                  </div>
                  <button
                    type="button"
                    className={action}
                    aria-label={`${name} ${draft.files[name] ? '교체' : '첨부'}`}
                    onClick={() => chooseFile(name)}
                  >
                    {draft.files[name] ? '교체' : '첨부'}
                  </button>
                </div>
                {draft.files[name] && (
                  <div className="mt-2 flex items-center justify-between gap-2 border-t border-[#d9dee4] pt-2">
                    <p className={`min-w-0 [overflow-wrap:anywhere] ${description}`}>
                      {draft.files[name]}
                    </p>
                    <button
                      type="button"
                      className={action}
                      aria-label={`${name} 삭제`}
                      onClick={() => removeFile(name)}
                    >
                      삭제
                    </button>
                  </div>
                )}
              </section>
            ))}
          </div>
        )
      case 9:
        return (
          <div className="space-y-3">
            <ReviewSection title="피해 출금계좌" edit={() => edit(2)}>
              <p className={description}>
                {debitAccount
                  ? `${debitAccount.title} · ${debitAccount.number}`
                  : '선택한 계좌가 없어요.'}
              </p>
            </ReviewSection>
            <ReviewSection title="피해 거래 및 사기이용계좌" edit={() => edit(3)}>
              <DetailList items={[[`피해 거래 ${selected.length}건`, won(total)]]} />
              <ul className={`mt-2 space-y-2 ${description}`}>
                {selected.map((entry) => (
                  <li key={`${entry.date}-${entry.time}`}>
                    <p>
                      {entry.date.replace(/-/g, '.')} {entry.time} · {won(entry.amount)}
                    </p>
                    <p>
                      {entry.recipient.bank} {entry.recipient.account}
                    </p>
                  </li>
                ))}
              </ul>
            </ReviewSection>
            <ReviewSection title="피해자 정보">
              <DetailList items={applicant} />
            </ReviewSection>
            <ReviewSection title="피해 경위" edit={() => edit(6)}>
              <DetailList
                items={[['최초 피해 인지', draft.incident.replace('T', ' ') || '미입력']]}
              />
              <p className={`mt-2 whitespace-pre-wrap [overflow-wrap:anywhere] ${description}`}>
                {draft.story || '작성한 피해 경위가 없어요.'}
              </p>
              {draft.notes && (
                <p className={`mt-2 whitespace-pre-wrap [overflow-wrap:anywhere] ${description}`}>
                  기타 참고사항 · {draft.notes}
                </p>
              )}
            </ReviewSection>
            <ReviewSection title="환급받을 계좌" edit={() => edit(7)}>
              <p className={description}>
                {refundAccount
                  ? `${refundAccount.title} · ${refundAccount.number}`
                  : '선택한 계좌가 없어요.'}
              </p>
            </ReviewSection>
            <ReviewSection title="증빙서류" edit={() => edit(8)}>
              {evidence.length ? (
                <DetailList items={evidence.map(({ name }) => [name, draft.files[name]])} />
              ) : (
                <p className={description}>첨부한 서류가 없어요.</p>
              )}
            </ReviewSection>
          </div>
        )
      case 10:
        return (
          <div className="space-y-4">
            <div className={panel}>
              <DetailList
                items={[
                  ['신청인', applicant[0][1]],
                  [`피해 거래 ${selected.length}건`, won(total)],
                  ['증빙서류', `${evidence.length}건`],
                ]}
              />
            </div>
            <label className="flex min-h-12 items-center gap-3 rounded-[10px] border-2 border-transparent bg-[#f0f1f3] px-3.5 py-3 has-checked:border-[#2086e7] has-checked:bg-[#edf5fd]">
              <input
                type="checkbox"
                checked={agreed}
                onChange={(event) => setAgreed(event.target.checked)}
                className={`size-5 shrink-0 accent-[#1975ce] ${focus}`}
              />
              <span className="text-sm font-semibold break-keep">
                신청 내용을 확인했으며 전자서명에 동의해요.
              </span>
            </label>
            <p className={description}>
              미리보기용 전자서명이에요. 신청 내역은 이 브라우저에 저장돼요.
            </p>
          </div>
        )
    }
  }

  return (
    <ApplicationStepLayout
      step={step}
      title={titles[step - 2]}
      onBack={previous}
      onExit={() => setModal('exit')}
      footer={
        <div className="grid grid-cols-[auto_minmax(0,1fr)] gap-2.5">
          <button
            type="button"
            className={`min-h-13 rounded-[14px] border border-[#cbd9e7] bg-white px-3.5 py-2 text-sm font-bold whitespace-nowrap text-[#345071] hover:bg-[#f4f8fe] ${focus}`}
            onClick={save}
          >
            임시 저장
          </button>
          <button
            type="button"
            className={applicationButton}
            disabled={!stageReady}
            onClick={advance}
          >
            {step === 10 ? '전자서명하고 제출' : editing && step >= 4 ? '확인하고 돌아가기' : '다음'}
          </button>
        </div>
      }
    >
      {renderStep()}
    </ApplicationStepLayout>
  )
}
