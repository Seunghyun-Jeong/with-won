import { type Submission } from '@/application'
import { Icon } from '@/components/ui'
import { useNavigation } from '@/navigation'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'

const receiptDate = new Intl.DateTimeFormat('ko-KR', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Asia/Seoul',
})

export function ApplicationCompleteScreen({ submission }: { submission: Submission }) {
  const { go } = useNavigation()
  return (
    <ApplicationStepLayout
      step={11}
      title="피해구제 서류 제출을 완료했어요"
      footer={
        <button type="button" className={applicationButton} onClick={() => go('submissionHistory')}>
          신청내역 조회하기
        </button>
      }
    >
      <div className="space-y-4">
        <section aria-label="접수 정보" className="rounded-xl bg-[#f4f5f7] p-4">
          <p className="mb-4 flex items-center gap-2 font-semibold text-[#0864ba]">
            <span className="grid size-7 place-items-center rounded-full bg-[#e5f2ff]">
              <Icon name="check" size={18} />
            </span>
            접수 완료
          </p>
          <dl className="space-y-3 text-sm">
            <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
              <dt className="text-[#545d65]">접수번호</dt>
              <dd className="font-semibold">{submission.receiptNumber}</dd>
            </div>
            <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
              <dt className="text-[#545d65]">접수 일시</dt>
              <dd className="font-semibold">
                {submission.submittedAt
                  ? receiptDate.format(new Date(submission.submittedAt))
                  : '일시 미기록'}
              </dd>
            </div>
          </dl>
        </section>
        <p className="text-sm leading-relaxed break-keep text-[#545d65]">
          접수 후에는 제출 서류를 검토하고, 필요하면 보완을 요청해요. 접수한 내용은 신청내역에서
          확인할 수 있어요.
        </p>
        <p className="text-sm leading-relaxed break-keep text-[#545d65]">
          이 접수 내역은 미리보기용으로 이 브라우저에 저장돼요.
        </p>
      </div>
    </ApplicationStepLayout>
  )
}
