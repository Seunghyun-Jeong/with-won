import { ScreenLayout } from '@/components/ScreenLayout'
import { button, field, Card, Notice, Heading } from '@/components/ui'
import { type Draft } from '@/application'
import { useNavigation } from '@/navigation'
import { ApplicationDatePicker } from '../application/ApplicationDatePicker'
import { compensationDateIssue, compensationStartDate, validApplicationDate } from '../application/applicationDates'

type AdditionalApplicationFormScreenProps = {
  draft: Draft
  update: (value: Partial<Draft>) => void
  save: () => void
}

export function AdditionalApplicationFormScreen({
  draft,
  update,
  save,
}: AdditionalApplicationFormScreenProps) {
  const { go } = useNavigation()
  const compensationIssue = compensationDateIssue(draft.occurrenceDate, draft.incident)
  const valid = validApplicationDate(draft.occurrenceDate, compensationStartDate)
    && validApplicationDate(draft.incident) && Boolean(draft.story.trim()) && !compensationIssue
  return (
    <ScreenLayout
      title="추가 절차 작성"
      footer={
        <button
          className={button}
          disabled={!valid}
          onClick={() => go('additionalReview')}
        >
          추가 신청 확인
        </button>
      }
    >
      <Heading title="자율배상을 추가 신청해요" description="기존 환급 절차는 계속 진행돼요." />
      <div className="space-y-4">
        <Card title="기존 환급 신청" badge="신청함">
          기존 거래·증빙 · 읽기 전용
        </Card>
        <>
          <Notice title="기존 제출 자료 · 읽기 전용">
            이미 제출한 거래와 필수 서류를 그대로 사용해요.
          </Notice>
          <div className="text-sm font-bold">
            <p>사고 발생일 · 필수</p>
            <ApplicationDatePicker
              label="사고 발생일"
              value={draft.occurrenceDate}
              min={compensationStartDate}
              onChange={(occurrenceDate) => update({ occurrenceDate })}
              className={field}
              required
            />
          </div>
          <div className="text-sm font-bold">
            <p>최초 사고 인지 일시 · 필수</p>
            <ApplicationDatePicker
              label="최초 사고 인지 일시"
              type="datetime-local"
              value={draft.incident}
              onChange={(incident) => update({ incident })}
              className={field}
              required
            />
          </div>
          {compensationIssue && <p role="status" className="text-sm break-keep text-[#a23a19]">{compensationIssue}</p>}
          <label className="block text-sm font-bold">
            사고 경위 · 필수
            <textarea
              aria-label="추가 신청 사고 경위"
              value={draft.story}
              onChange={(e) => update({ story: e.target.value })}
              className={`${field} min-h-28`}
            />
          </label>
          <button onClick={save} className={`${button} !bg-[#e9f2ff] !text-[#003bb5]`}>
            임시 저장
          </button>
        </>
      </div>
    </ScreenLayout>
  )
}
