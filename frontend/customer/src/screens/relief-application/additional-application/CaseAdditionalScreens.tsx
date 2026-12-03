import { useState } from 'react'
import { procedureNames, type Procedure } from '@/application'
import { Icon } from '@/components/ui'
import { ApplicationDatePicker } from '../application/ApplicationDatePicker'
import { compensationDateIssue, compensationStartDate } from '../application/applicationDates'
import {
  additionalApplicationReady,
  caseDate,
  type AdditionalAnswers,
  type CaseActivity,
  type ReliefCase,
} from '../cases/caseHistory'
import {
  CaseFacts,
  HistoryButton,
  HistoryFacts,
  HistoryLayout,
  HistoryLink,
  HistoryNotice,
  historyCard,
  historyCopy,
  historySecondary,
  historySubheading,
} from '../cases/HistoryLayout'

const field =
  'w-full rounded-xl border border-[#c9d8e6] bg-white px-3 py-2.5 text-base font-normal focus-visible:outline-2 focus-visible:outline-[#126ac0]'
const pledgeVersion = '2026.11 · 미리보기'

type FormProps = {
  item: ReliefCase
  procedure: Procedure
  applicantName: string
  answers: AdditionalAnswers
  onBack: () => void
}

export function CaseAdditionalForm({
  item,
  procedure,
  applicantName,
  answers,
  onBack,
  onChange,
  onSave,
  onReview,
}: FormProps & {
  onChange: (answers: AdditionalAnswers) => void
  onSave: () => boolean
  onReview: () => void
}) {
  const [saveStatus, setSaveStatus] = useState<'saved' | 'failed'>()
  const name = procedureNames[procedure]
  const retry = item.request === 'ended' || item.compensation === 'returned'
  const valid = additionalApplicationReady(procedure, answers)
  const compensationIssue = procedure === 'compensation'
    ? compensationDateIssue(answers.occurrenceDate ?? '', answers.incident)
    : ''
  return (
    <HistoryLayout
      title={retry ? '다시 신청' : '추가 절차 작성'}
      heading={`${name}${retry ? '을 다시 신청해요' : '을 추가 신청해요'}`}
      description={`${item.id} · 기존에 제출한 자료를 확인할 수 있어요.`}
      onBack={onBack}
      footer={
        <div className="grid grid-cols-[auto_minmax(0,1fr)] gap-2">
          <button
            type="button"
            className={historySecondary}
            onClick={() => setSaveStatus(onSave() ? 'saved' : 'failed')}
          >
            임시 저장
          </button>
          <HistoryButton onClick={onReview} disabled={!valid}>
            {retry ? '다시 신청 확인' : '추가 신청 확인'}
          </HistoryButton>
        </div>
      }
    >
      <HistoryNotice title="기존 제출 자료">
        이미 제출한 거래와 증빙은 이 신청의 제출 내역에 남아 있어요.
      </HistoryNotice>
      <div className="space-y-4">
        <div className={historyCard}>
          <HistoryFacts rows={[['신청인', applicantName]]} />
        </div>
        {procedure === 'compensation' && (
          <div className="space-y-2 text-sm font-bold">
            <p>사고 발생일 · 필수</p>
            <ApplicationDatePicker
              label="사고 발생일"
              required
              className={field}
              min={compensationStartDate}
              value={answers.occurrenceDate ?? ''}
              onChange={(occurrenceDate) => onChange({ ...answers, occurrenceDate })}
            />
          </div>
        )}
        <div className="space-y-2 text-sm font-bold">
          <p>최초 피해 인지 일시 · 필수</p>
          <ApplicationDatePicker
            label="최초 피해 인지 일시"
            type="datetime-local"
            required
            className={field}
            value={answers.incident}
            onChange={(incident) => onChange({ ...answers, incident })}
          />
        </div>
        {compensationIssue && <p role="status" className="text-sm break-keep text-[#a23a19]">{compensationIssue}</p>}
        <label className="block space-y-2 text-sm font-bold">
          피해 경위 · 필수
          <textarea
            className={`${field} min-h-28`}
            rows={4}
            required
            maxLength={2000}
            value={answers.story}
            onChange={(event) => onChange({ ...answers, story: event.currentTarget.value })}
            placeholder="피해 사실을 확인한 경위와 이체 과정을 알려 주세요."
          />
        </label>
        {procedure === 'compensation' && (
          <fieldset className="space-y-2">
            <legend className="text-sm font-bold">피해 거래를 직접 이체했나요? · 필수</legend>
            <div className="grid grid-cols-2 gap-2">
              {(['yes', 'no'] as const).map((value) => (
                <label
                  key={value}
                  className="flex min-h-11 items-center justify-center gap-2 rounded-xl border border-[#c9d8e6] px-3 text-sm font-semibold has-checked:border-[#1975ce] has-checked:bg-[#edf5fd]"
                >
                  <input
                    type="radio"
                    className="accent-[#1975ce]"
                    name="direct-transfer"
                    checked={answers.directTransfer === value}
                    onChange={() => onChange({ ...answers, directTransfer: value })}
                  />
                  {value === 'yes' ? '네' : '아니요'}
                </label>
              ))}
            </div>
          </fieldset>
        )}
        {saveStatus && (
          <p role="status" className={historyCopy}>
            {saveStatus === 'saved'
              ? '이 브라우저에 임시 저장했어요.'
              : '임시 저장에 실패했어요. 입력 내용은 유지돼요.'}
          </p>
        )}
      </div>
    </HistoryLayout>
  )
}

export function CaseAdditionalReview({
  item,
  procedure,
  applicantName,
  answers,
  onBack,
  agreed,
  setAgreed,
  onPledge,
  onSubmit,
}: FormProps & {
  agreed: boolean
  setAgreed: (next: boolean) => void
  onPledge: () => void
  onSubmit: () => boolean
}) {
  const [error, setError] = useState(false)
  const name = procedureNames[procedure]
  return (
    <HistoryLayout
      title="추가 신청 확인"
      heading="제출할 신청 내용을 확인해 주세요"
      description={`이번에는 ${name} 신청서를 제출해요.`}
      onBack={onBack}
      footer={
        <HistoryButton
          onClick={() => {
            if (!onSubmit()) setError(true)
          }}
          disabled={!agreed}
        >
          {error ? '다시 제출하기' : `${name} 제출하기`}
        </HistoryButton>
      }
    >
      <CaseFacts item={item} />
      <div className={`${historyCard} space-y-3`}>
        <h3 className={historySubheading}>새로 제출할 신청서</h3>
        <HistoryFacts
          rows={[
            ['신청인', applicantName],
            ['신청 유형', name],
            ...(answers.occurrenceDate ? [['사고 발생일', answers.occurrenceDate] as const] : []),
            ['최초 피해 인지 일시', answers.incident.replace('T', ' ')],
          ]}
        />
        <p className={`whitespace-pre-wrap [overflow-wrap:anywhere] ${historyCopy}`}>{answers.story}</p>
      </div>
      <HistoryLink
        title="신청 확약 전문 보기"
        detail={`적용 버전 · ${pledgeVersion}`}
        onClick={onPledge}
      />
      <label className="flex min-h-13 items-center gap-3 rounded-xl border-2 border-[#d9dee4] bg-white p-3.5 text-sm font-bold has-checked:border-[#1975ce] has-checked:bg-[#edf5fd]">
        <input
          type="checkbox"
          className="size-5 shrink-0 accent-[#1975ce]"
          checked={agreed}
          onChange={(event) => setAgreed(event.currentTarget.checked)}
        />
        신청 내용과 확약을 확인했어요 (필수)
      </label>
      {error && (
        <div role="alert">
          <HistoryNotice title="신청을 저장하지 못했어요" tone="error">
            입력 내용은 유지돼요. 다시 시도해 주세요.
          </HistoryNotice>
        </div>
      )}
    </HistoryLayout>
  )
}

export function CasePledge({ onBack }: { onBack: () => void }) {
  return (
    <HistoryLayout
      title="신청 확약 확인"
      heading="제출 전 신청 확약"
      description="내용을 확인한 뒤 제출 확인 화면에서 동의해 주세요."
      onBack={onBack}
      footer={<HistoryButton onClick={onBack}>확인하고 돌아가기</HistoryButton>}
    >
      <div className={`${historyCard} space-y-3`}>
        <HistoryFacts rows={[['적용 버전', pledgeVersion]]} />
        <ol className="list-decimal space-y-3 border-t border-[#e6edf3] pt-4 pl-5 text-sm leading-relaxed break-keep text-[#545d65]">
          <li>신청 정보와 첨부 자료는 실제 피해 사실과 일치하도록 작성했어요.</li>
          <li>신청한 내용에 정정이나 보완이 필요하면 안내에 따라 추가 자료를 제출할 수 있어요.</li>
          <li>접수 후 제출 내용과 진행 상태는 신청내역에서 확인할 수 있어요.</li>
        </ol>
      </div>
    </HistoryLayout>
  )
}

export function CaseAdditionalComplete({
  item,
  activity,
  onBack,
}: {
  item: ReliefCase
  activity?: CaseActivity
  onBack: () => void
}) {
  const submission = activity?.additional
  if (!submission) return null
  const name = procedureNames[submission.procedure]
  return (
    <HistoryLayout
      title="추가 신청 접수 완료"
      heading={`${name} 신청이 접수됐어요`}
      description="신청 진행 현황에서 추가로 접수한 절차를 확인할 수 있어요."
      onBack={onBack}
      footer={<HistoryButton onClick={onBack}>신청 진행 현황 보기</HistoryButton>}
    >
      <div className="space-y-4 rounded-xl bg-[#f4f7f9] p-4">
        <p className="flex items-center gap-2 font-bold text-[#0864ba]">
          <Icon name="check" size={18} /> 추가 신청 접수 완료
        </p>
        <HistoryFacts
          rows={[
            ['접수번호', item.id],
            ...(submission.applicantName ? [['신청인', submission.applicantName] as const] : []),
            ['신청 유형', name],
            ['접수 일시', caseDate(submission.submittedAt, true)],
          ]}
        />
      </div>
      <p className={historyCopy}>이 미리보기의 접수 내역은 현재 브라우저에 저장돼요.</p>
    </HistoryLayout>
  )
}
