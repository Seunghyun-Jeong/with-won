import { useState } from 'react'
import { applicationProcedures, procedureNames, type Procedure } from '@/application'
import type { ApplicationConfig } from '@/customerApi'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'
import { evidenceApplicationSteps } from './evidenceApplication'

const consentDetails = [
  ['이용 목적', '신청인과 피해 거래를 확인하고 신청서를 준비해요.'],
  ['수집 항목', '이름, 생년월일, 주소, 연락처, 피해 거래 내역, 피해 경위 및 제출 서류'],
  ['저장 위치', '임시 저장하거나 제출하면 이 브라우저에 기록을 보관해요.'],
  ['동의 거부', '동의를 거부할 수 있어요. 거부하면 앱에서 피해구제 신청을 계속할 수 없어요.'],
] as const

export function ApplicationPrivacyConsentScreen({
  accepted,
  config,
  procedures,
  evidenceIntake,
  busy,
  locked,
  onContinue,
}: {
  accepted: boolean
  config?: ApplicationConfig
  procedures: readonly Procedure[]
  evidenceIntake: boolean
  busy?: boolean
  locked?: boolean
  onContinue: (procedures: readonly Procedure[]) => void
}) {
  const [checked, setChecked] = useState(accepted)
  const [selected, setSelected] = useState(procedures)
  const [agreements, setAgreements] = useState<string[]>([])

  if (config) {
    const forms = config.consentForms.filter(({ consentType }) => consentType !== 'SUBMISSION')
    const totalSteps = evidenceIntake ? evidenceApplicationSteps(selected.length ? selected : procedures).totalSteps : undefined
    return (
      <ApplicationStepLayout step={2} totalSteps={totalSteps} title="신청 절차 및 정보 이용 동의" footer={
        <button type="button" className={applicationButton}
          disabled={busy || !selected.length || forms.length !== 2 || agreements.length !== forms.length}
          onClick={() => onContinue(selected)}>
          {busy ? '등록하고 있어요' : '동의하고 다음'}
        </button>
      }>
        <fieldset disabled={busy || locked} className="space-y-2">
          <legend className="mb-2 font-bold">신청할 절차</legend>
          {applicationProcedures.map((procedure) => (
            <label key={procedure} className="flex min-h-11 items-center gap-3 rounded-xl bg-[#edf5fd] px-4 py-2">
              <input type="checkbox" checked={selected.includes(procedure)} onChange={(event) => {
                const enabled = event.target.checked
                setSelected((previous) => enabled ? [...previous, procedure] : previous.filter((item) => item !== procedure))
              }} />
              {procedureNames[procedure]}
            </label>
          ))}
        </fieldset>
        <fieldset disabled={busy} className="mt-6 space-y-3">
          <legend className="mb-2 font-bold">필수 동의</legend>
          {forms.map(({ consentType, consentVersion, content }) => (
            <label key={consentType} className="block space-y-2 rounded-xl border border-[#d9dee4] p-4">
              <span className="flex items-center gap-2 font-semibold">
                <input type="checkbox" checked={agreements.includes(consentType)} onChange={(event) => {
                  const agreed = event.target.checked
                  setAgreements((previous) => agreed ? [...previous, consentType] : previous.filter((item) => item !== consentType))
                }} />
                {consentType === 'PRIVACY' ? '개인정보 수집·이용 동의' : '외부 AI 처리 동의'}
              </span>
              <span className="block text-sm leading-relaxed text-[#545d65]">{content}</span>
              <span className="block text-xs text-[#545d65]">{consentVersion}</span>
            </label>
          ))}
        </fieldset>
      </ApplicationStepLayout>
    )
  }

  return (
    <ApplicationStepLayout
      step={2}
      title="개인정보 수집·이용 동의"
      footer={
        <button type="button" className={applicationButton} disabled={!checked} onClick={() => onContinue(procedures)}>
          다음
        </button>
      }
    >
      <div className="space-y-3.5 break-keep">
        <p className="text-sm leading-relaxed text-[#545d65]">
          신청서를 작성하기 전에 정보 이용 범위를 확인해 주세요.
        </p>

        <section aria-labelledby="privacy-details" className="space-y-3 rounded-xl bg-[#f4f5f7] p-4">
          <h3 id="privacy-details" className="text-base font-bold">수집·이용 안내</h3>
          <dl className="space-y-3 text-[13px] leading-relaxed">
            {consentDetails.map(([label, detail]) => (
              <div key={label} className="grid grid-cols-[4rem_minmax(0,1fr)] gap-2.5">
                <dt className="font-bold">{label}</dt>
                <dd className="text-[#545d65]">{detail}</dd>
              </div>
            ))}
          </dl>
        </section>

        <section aria-labelledby="privacy-sharing" className="space-y-1 rounded-xl bg-[#edf5fd] px-4 py-3.5">
          <h3 id="privacy-sharing" className="text-sm font-bold text-[#14538b]">관계기관 제공 안내</h3>
          <p className="text-[13px] leading-relaxed text-[#545d65]">
            실제 피해구제 절차에서는 지급정지·환급에 필요한 신청인 정보와 피해 내역이 관계 법령에 따라
            사기이용계좌를 관리하는 금융회사와 금융감독원에 제공될 수 있어요.
          </p>
        </section>

        <label className="flex min-h-16 items-center gap-3 rounded-xl border-2 border-[#d9dee4] bg-white px-3.5 py-2.5 has-checked:border-[#2086e7] has-checked:bg-[#edf5fd]">
          <input
            type="checkbox"
            checked={checked}
            onChange={(event) => setChecked(event.target.checked)}
            className="size-5 shrink-0 accent-[#1975ce] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0]"
          />
          <span className="text-sm font-bold">
            <span className="block text-xs text-[#14538b]">필수</span>
            개인정보 수집·이용에 동의해요
          </span>
        </label>
      </div>
    </ApplicationStepLayout>
  )
}
