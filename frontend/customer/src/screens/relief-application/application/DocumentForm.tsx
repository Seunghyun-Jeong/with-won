import { useId, type ReactNode } from 'react'
import type { Field, FormKey, FormModel, SnapshotSection } from './submissionDocuments'
import { documentNames, isRequiredInput, officialFormUrl, refundRequirements, requiredInputMessage } from './submissionDocuments'
import { inputStyle, mutedText } from './DocumentAttachments'
import { ApplicationDatePicker } from './ApplicationDatePicker'
import { ApplicationTimePicker } from './ApplicationTimePicker'

const blueLabel = 'rounded-md bg-[#e8f3ff] px-2 py-0.5 text-xs font-bold text-[#1264ad]'
const greyLabel = 'rounded-md bg-[#edf1f5] px-2 py-0.5 text-xs font-semibold text-[#4f5c68]'

export function FieldInput({
  item,
  value,
  onChange,
  automatic = false,
  shared = [],
  question = false,
  disabled = false,
  showMissing = false,
}: {
  item: Field
  value: string
  onChange: (value: string) => void
  automatic?: boolean
  shared?: string[]
  question?: boolean
  disabled?: boolean
  showMissing?: boolean
}) {
  const suggestionsId = useId()
  const missingMessage = showMissing && isRequiredInput(item) && !value.trim()
    ? requiredInputMessage(item.label, item.choices || item.type === 'date' || item.type === 'datetime-local' ? '선택' : '입력')
    : ''
  const validationMessage = missingMessage || item.error
  const label = (
    <span className="flex flex-wrap items-baseline gap-x-2 gap-y-1">
      <span className="font-bold">{item.label}</span>
      {item.bank && <span className={greyLabel}>은행 기재</span>}
      {automatic && <span className={blueLabel}>자동 입력</span>}
      {item.optional && <span className={greyLabel}>선택</span>}
      {isRequiredInput(item) && (
        <span className={blueLabel}>필수</span>
      )}
    </span>
  )
  const hint = (
    <>
      {validationMessage && <span role="alert" className="block text-xs leading-relaxed text-[#a23a19]">{validationMessage}</span>}
      {item.hint && <span className="block text-xs leading-relaxed text-[#586572]">{item.hint}</span>}
      {shared.length > 1 && (
        <span className="block text-xs leading-relaxed text-[#586572]">
          반영 서류 · {shared.join(' / ')}
        </span>
      )}
    </>
  )

  if (item.checkbox) {
    return <label data-document-field={item.key} className="flex min-h-11 items-start gap-2 rounded-lg border border-[#d6e2ee] p-3 text-sm">
      <input type="checkbox" className="mt-0.5 size-4 shrink-0 accent-[#1975ce]" checked={value === '예'}
        disabled={disabled} onChange={(event) => onChange(event.target.checked ? '예' : '아니오')} />
      <span>{item.label}</span>
    </label>
  }

  if (item.readOnly && (item.type === 'datetime-local' || item.type === 'date')) {
    return <div data-document-field={item.key} className="space-y-1.5 text-sm">
      {label}
      <p className={inputStyle}>{value.replace('T', ' ')}</p>
      {hint}
    </div>
  }
  if (question && item.choices) {
    return (
      <fieldset data-document-field={item.key} disabled={disabled} className="min-w-0 space-y-2 text-sm">
        <legend className="mb-2">{label}</legend>
        <div className={`grid gap-1.5 ${item.choices.length === 3 ? 'grid-cols-1 min-[370px]:grid-cols-3' : 'grid-cols-2 min-[370px]:grid-cols-4'}`}>
          {item.choices.map((choice) => (
            <label
              key={choice}
              className="flex min-h-11 cursor-pointer items-center gap-1 rounded-lg border border-[#d6e2ee] px-2 py-1 text-xs font-semibold break-keep has-checked:border-[#1975ce] has-checked:bg-[#edf6ff]"
            >
              <input
                type="radio"
                name={item.key}
                className="size-3.5 shrink-0 accent-[#1975ce]"
                checked={value === choice}
                required={!item.optional}
                onChange={() => onChange(choice)}
              />
              {choice}
            </label>
          ))}
        </div>
        {hint}
      </fieldset>
    )
  }

  if (item.type === 'date' || item.type === 'datetime-local') {
    return (
      <div data-document-field={item.key} className="space-y-1.5 text-sm break-keep">
        {label}
        <ApplicationDatePicker
          label={item.label}
          type={item.type}
          value={value}
          onChange={onChange}
          min={item.minDate}
          required={!item.optional}
          confirmTime={item.confirmTime}
          allowDateOnly={item.allowDateOnly}
        />
        {hint}
      </div>
    )
  }

  if (item.type === 'time') {
    return (
      <div data-document-field={item.key} className="space-y-1.5 text-sm break-keep">
        {label}
        <ApplicationTimePicker label={item.label} value={value} onChange={onChange} />
        {hint}
      </div>
    )
  }

  return (
    <label data-document-field={item.key} className="block space-y-1.5 text-sm break-keep">
      {label}
      {item.choices ? (
        <select
          className={inputStyle}
          value={value}
          onChange={(event) => onChange(event.target.value)}
          disabled={disabled}
          required={!item.optional}
        >
          <option value="">선택해 주세요</option>
          {item.choices.map((choice) => (
            <option key={choice}>{choice}</option>
          ))}
        </select>
      ) : item.type === 'textarea' ? (
        <textarea
          className={inputStyle}
          rows={4}
          maxLength={2000}
          value={value}
          onChange={(event) => onChange(event.target.value)}
          disabled={disabled}
          required={!item.optional}
        />
      ) : (
        <input
          className={inputStyle}
          type={item.type === 'amount' ? 'text' : (item.type ?? 'text')}
          inputMode={item.type === 'amount' ? 'numeric' : undefined}
          maxLength={item.type === 'amount' ? 15 : 200}
          list={item.suggestions ? suggestionsId : undefined}
          value={item.calculated && value ? Number(value).toLocaleString('ko-KR') + '원' : value}
          disabled={disabled || item.bank || item.calculated}
          readOnly={item.readOnly}
          required={isRequiredInput(item)}
          onChange={(event) => onChange(event.target.value)}
        />
      )}
      {item.suggestions && (
        <datalist id={suggestionsId}>
          {item.suggestions.map((suggestion) => <option key={suggestion} value={suggestion} />)}
        </datalist>
      )}
      {hint}
    </label>
  )
}

export function FormEditor({
  form,
  model,
  onChange,
  revised,
}: {
  form: FormKey
  model: FormModel
  onChange: (key: string, value: string) => void
  revised: Record<string, string>
}) {
  return (
    <div className="space-y-4">
      {form === 'refund' && (
        <p className={mutedText}>
          <a
            href={officialFormUrl}
            target="_blank"
            rel="noreferrer"
            className="font-bold text-[#1264ad] underline underline-offset-2"
          >
            시행령 별지 제1호서식 (2026. 9. 29. 개정)
          </a>
          의 항목을 반영했어요. 신청일과 신청인 서명은 서명 단계에서 기록해요.
        </p>
      )}
      {form === 'compensation' && (
        <p className={mutedText}>
          {model.compensationIssue || '신청 확인에서 책임분담 대상 거래의 직접 실행·승인 여부를 확인해 주세요.'}
        </p>
      )}
      {form === 'questionnaire' && (
        <p className={mutedText}>
          앞 단계에서 직접 입력한 거래 확인 내역을 표시해요. 각 질문에 본인이 확인한 사실을 선택해
          주세요. 비밀번호와 인증번호는 입력하지 마세요.
        </p>
      )}
      {model.sections[form].map(({ title, fields, note }) => (
        <DocumentFormSection key={title} title={title}>
          {note && <p className={mutedText}>{note}</p>}
          {fields.map((item) => (
            <FieldInput
              key={item.key}
              item={item}
              value={model.value(item)}
              onChange={(value) => onChange(item.key, value)}
              automatic={
                item.calculated || item.readOnly || (Boolean(model.defaults[item.key]) && !(item.key in revised))
              }
              shared={model.shared(item).map((key) => documentNames[key])}
              question={title === '사고 관련 확인 사항'}
              showMissing
            />
          ))}
        </DocumentFormSection>
      ))}
      {form === 'refund' && <Snapshot sections={[refundRequirements]} />}
    </div>
  )
}

export function DocumentFormSection({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section aria-label={title} className="space-y-4 rounded-2xl border border-[#e0e8ef] bg-white p-4">
      <h3 className="border-b border-[#edf1f6] pb-2 text-base font-bold text-[#203b57]">{title}</h3>
      {children}
    </section>
  )
}

export function Snapshot({ sections }: { sections: SnapshotSection[] }) {
  return (
    <div className="space-y-4">
      {sections.map(({ title, items, note }) => (
        <section key={title} className="space-y-2">
          <h4 className="text-sm font-bold text-[#203b57]">{title}</h4>
          {note && <p className={mutedText}>{note}</p>}
          <dl className="overflow-hidden rounded-lg bg-[#f4f7fa] text-sm">
            {items.map(({ label, value }) => (
              <div
                key={label}
                className="grid grid-cols-[minmax(0,1fr)_minmax(0,1.2fr)] gap-2 border-b border-[#e4ebf2] px-3 py-2 last:border-b-0"
              >
                <dt className="break-keep text-[#4f5c68]">{label}</dt>
                <dd className="font-medium whitespace-pre-wrap [overflow-wrap:anywhere]">
                  {value || '—'}
                </dd>
              </div>
            ))}
          </dl>
        </section>
      ))}
    </div>
  )
}
