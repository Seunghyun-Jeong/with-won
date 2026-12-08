import { useState, type FormEvent } from 'react'
import { ScreenLayout } from '@/components/ScreenLayout'
import { button, secondary } from '@/components/ui'
import { formatPhone, phoneDigits, validContactEmail, type CustomerContact } from '@/customerProfile'
import { useNavigation } from '@/navigation'
import { koreaToday, validApplicationDate } from '@/screens/relief-application/application/applicationDates'

type EditProfileScreenProps = {
  contact: CustomerContact
  onSave: (contact: CustomerContact) => boolean | Promise<boolean>
  server?: boolean
}

const formId = 'customer-contact-form'
const fields = [
  { key: 'birthDate', label: '생년월일', type: 'date', autoComplete: 'bday' },
  { key: 'phone', label: '휴대폰번호', type: 'tel', autoComplete: 'section-mobile tel-national', placeholder: '010-1234-5678', maxLength: 24 },
  { key: 'email', label: '이메일', type: 'email', autoComplete: 'email', placeholder: 'name@example.com', maxLength: 200 },
  { key: 'telephone', label: '집전화번호', type: 'tel', autoComplete: 'section-home tel-national', placeholder: '02-123-4567', maxLength: 24 },
] as const
const inputStyle = 'block min-h-12 w-full min-w-0 rounded-xl border border-[#cdddf5] bg-white px-3.5 py-2.5 text-base text-[#152b4d] placeholder:text-[#6a7c93] focus:border-[#1975ce] focus:outline-2 focus:outline-[#1975ce] aria-invalid:border-[#aa372c]'

export function EditProfileScreen({ contact, onSave, server }: EditProfileScreenProps) {
  const { back } = useNavigation()
  const [values, setValues] = useState(contact)
  const [attempted, setAttempted] = useState(false)
  const [saving, setSaving] = useState(false)
  const phone = phoneDigits(values.phone)
  const telephone = phoneDigits(values.telephone)
  const email = values.email.trim()
  const birthDate = values.birthDate ?? ''
  const errors = {
    birthDate: birthDate && !validApplicationDate(birthDate, '1000-01-01') ? '생년월일을 확인해 주세요.' : '',
    phone: /^01[016789]\d{7,8}$/.test(phone) ? '' : '휴대폰번호를 확인해 주세요.',
    email: email && !validContactEmail(email) ? '이메일 주소를 확인해 주세요.' : '',
    telephone: telephone && !/^0(?:2|[3-6][1-5]|70|50[2-8])\d{7,8}$/.test(telephone)
      ? '지역번호를 포함한 집전화번호를 입력해 주세요.'
      : '',
  }

  const update = (key: keyof CustomerContact, value: string) => {
    setValues((previous) => ({ ...previous, [key]: value }))
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (saving) return
    setAttempted(true)
    const invalid = fields.find(({ key }) => errors[key])
    if (invalid) {
      event.currentTarget.querySelector<HTMLInputElement>(`[name="${invalid.key}"]`)?.focus()
      return
    }
    setSaving(true)
    try {
      if (await onSave({ birthDate, phone: formatPhone(phone), email, telephone: formatPhone(telephone), address: values.address.trim() })) back()
    } finally {
      setSaving(false)
    }
  }

  return (
    <ScreenLayout
      title="내정보 변경"
      variant="menu"
      hideScrollbar
      onBack={() => { if (!saving) back() }}
      footer={
        <div className="grid grid-cols-[1fr_2fr] gap-2.5">
          <button type="button" className={secondary} disabled={saving} onClick={back}>취소</button>
          <button type="submit" form={formId} className={button} disabled={saving}>{saving ? '저장 중' : '저장'}</button>
        </div>
      }
    >
      <section aria-labelledby="edit-profile-info" className="px-5 pt-9 pb-6 min-[390px]:px-6">
        <h2 id="edit-profile-info" className="text-[22px] font-bold text-[#152b4d]">개인정보</h2>
        <p className="mt-2 text-sm leading-relaxed break-keep text-[#52657c]">
          {server ? '계정에 저장한 정보가 피해구제 서류 작성에 사용돼요.' : '이 브라우저에 저장한 정보가 피해구제 서류 작성에 사용돼요.'}
        </p>
        <form id={formId} noValidate onSubmit={save} className="mt-5 space-y-4 rounded-[18px] border border-[#dce6f2] bg-[#f6f9fe] p-4">
          {fields.map(({ key, label, type, autoComplete, ...inputOptions }) => {
            const fieldId = `${formId}-${key}`
            const error = attempted ? errors[key] : ''
            return (
              <div key={key} className="space-y-1.5">
                <label htmlFor={fieldId} className="block text-sm font-semibold text-[#152b4d]">{label}</label>
                <input
                  id={fieldId}
                  name={key}
                  type={type}
                  autoComplete={autoComplete}
                  {...inputOptions}
                  className={inputStyle}
                  min={key === 'birthDate' ? '1000-01-01' : undefined}
                  max={key === 'birthDate' ? koreaToday() : undefined}
                  required={key === 'phone'}
                  value={values[key] ?? ''}
                  onChange={(event) => update(key, event.target.value)}
                  aria-invalid={error ? true : undefined}
                  aria-describedby={error ? `${fieldId}-error` : undefined}
                />
                {error && <p id={`${fieldId}-error`} role="alert" className="text-xs text-[#aa372c]">{error}</p>}
              </div>
            )
          })}
          <div className="space-y-1.5">
            <label htmlFor={`${formId}-address`} className="block text-sm font-semibold text-[#152b4d]">집주소</label>
            <textarea
              id={`${formId}-address`}
              name="address"
              autoComplete="street-address"
              placeholder="도로명과 건물번호, 동·호수를 입력해 주세요"
              className={`${inputStyle} resize-y`}
              rows={2}
              maxLength={200}
              value={values.address}
              onChange={(event) => update('address', event.target.value)}
            />
          </div>
        </form>
      </section>
    </ScreenLayout>
  )
}
