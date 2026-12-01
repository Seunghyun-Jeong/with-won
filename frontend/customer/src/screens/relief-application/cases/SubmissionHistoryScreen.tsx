import * as Dialog from '@radix-ui/react-dialog'
import { useState } from 'react'
import { recentSubmissions, won, type Submission } from '@/application'
import { ScreenLayout } from '@/components/ScreenLayout'
import { Icon } from '@/components/ui'
import { useNavigation } from '@/navigation'

const dateFormat = new Intl.DateTimeFormat('ko-KR', {
  dateStyle: 'medium',
  timeStyle: 'medium',
})
const card = 'rounded-[18px] border border-[#e1e5e9] bg-white p-4'

function formatSubmissionDate(submittedAt: Submission['submittedAt']) {
  return submittedAt ? dateFormat.format(new Date(submittedAt)) : '신청일 미기록'
}

export function SubmissionHistoryScreen({ submissions }: { submissions: Submission[] }) {
  const { back } = useNavigation()
  const [selectedDate, setSelectedDate] = useState<Submission['submittedAt'] | undefined>()
  const [pickerOpen, setPickerOpen] = useState(false)
  const recent = recentSubmissions(submissions)
  const selected = recent.find((submission) => submission.submittedAt === selectedDate)

  return (
    <ScreenLayout
      variant="menu"
      title="비대면 피해구제 서류제출 내역"
      footer={
        <button
          type="button"
          className="min-h-13 w-full rounded-[14px] bg-[#1975ce] px-5 py-3.5 text-base font-bold text-white hover:bg-[#1365b6] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0]"
          onClick={back}
        >
          확인
        </button>
      }
    >
      <div className="space-y-8 px-5 py-6 min-[390px]:px-6">
        <section aria-label="제출 내역 요약" className="space-y-4">
          <h2 className="text-[24px] leading-snug font-extrabold break-keep">
            총 <span className="text-[#0871da]">{recent.length}건</span>의 신청 내역이 있어요
          </h2>
          <aside className="flex items-center gap-2 rounded-2xl bg-[#f4f5f7] px-3 py-4 text-[#30363a]">
            <span
              aria-hidden="true"
              className="grid size-4 shrink-0 place-items-center rounded-full bg-[#68727b] text-[10px] leading-none font-bold text-white"
            >
              i
            </span>
            <div className="@container min-w-0 flex-1">
              <p className="text-[min(0.75rem,3.75cqw)] leading-normal whitespace-nowrap">
                신청한 내역 중 최근 6개월 이내 신청건만 조회할 수 있어요
              </p>
            </div>
          </aside>
        </section>

        <section aria-labelledby="submission-date-heading">
          <h2 id="submission-date-heading" className="mb-3 text-lg font-bold">신청일</h2>
          <Dialog.Root open={pickerOpen} onOpenChange={setPickerOpen}>
            <Dialog.Trigger asChild>
              <button
                type="button"
                className={`${card} flex min-h-14 w-full items-center justify-between gap-3 text-left hover:border-[#92b9de] focus-visible:outline-2 focus-visible:outline-[#126ac0]`}
              >
                <span>
                  <span className="block text-xs font-semibold text-[#545d65]">신청일</span>
                  <span className={`mt-1 block text-sm font-bold ${selected ? 'text-[#30363a]' : 'text-[#68727b]'}`}>
                    {selected ? formatSubmissionDate(selected.submittedAt) : '선택'}
                  </span>
                </span>
                <span aria-hidden="true" className="shrink-0 rotate-90 text-[#30363a]">
                  <Icon name="arrow" size={18} />
                </span>
              </button>
            </Dialog.Trigger>
            <Dialog.Portal>
              <Dialog.Overlay className="fixed inset-0 z-40 bg-black/55" />
              <Dialog.Content className="fixed top-[min(100dvh,840px)] left-1/2 z-50 flex max-h-[65dvh] min-h-56 w-full max-w-[420px] -translate-x-1/2 -translate-y-full flex-col rounded-t-[26px] bg-white px-5 pt-4 pb-[max(20px,env(safe-area-inset-bottom))] text-[#30363a] shadow-xl">
                <div aria-hidden="true" className="mx-auto mb-3 h-1 w-10 shrink-0 rounded-full bg-[#d7dce1]" />
                <div className="mb-3 flex items-center justify-between gap-3">
                  <Dialog.Title className="text-xl font-bold">신청한 일시 선택</Dialog.Title>
                  <Dialog.Close aria-label="닫기" className="grid size-11 shrink-0 place-items-center rounded-xl hover:bg-[#f4f5f7] focus-visible:outline-2">
                    <Icon name="close" />
                  </Dialog.Close>
                </div>
                <Dialog.Description className={recent.length ? 'sr-only' : 'rounded-xl bg-[#f4f5f7] p-4 text-sm text-[#545d65]'}>
                  {recent.length ? '조회할 신청 일시를 선택해 주세요.' : '선택할 수 있는 신청 내역이 없어요.'}
                </Dialog.Description>
                <ul className="min-h-0 space-y-2 overflow-y-auto">
                  {recent.map(({ submittedAt }) => (
                    <li key={submittedAt ?? 'legacy'}>
                      <button
                        type="button"
                        aria-pressed={selectedDate === submittedAt}
                        className="flex min-h-12 w-full items-center justify-between gap-2 rounded-xl border border-[#e1e5e9] px-4 py-3 text-left text-sm font-semibold hover:bg-[#f4f5f7] focus-visible:outline-2 focus-visible:-outline-offset-2 aria-pressed:border-[#92b9de] aria-pressed:bg-blue-50"
                        onClick={() => {
                          setSelectedDate(submittedAt)
                          setPickerOpen(false)
                        }}
                      >
                        {formatSubmissionDate(submittedAt)}
                        {selectedDate === submittedAt && <Icon name="check" size={18} />}
                      </button>
                    </li>
                  ))}
                </ul>
              </Dialog.Content>
            </Dialog.Portal>
          </Dialog.Root>
        </section>

        <section aria-labelledby="submission-history-heading">
          <h2 id="submission-history-heading" className="mb-3 text-lg font-bold">신청내역</h2>
          <div aria-live="polite">
            {selected?.summary ? (
              <div className={card}>
                <p className="font-bold">{selected.summary.procedures.join(' · ') || '피해구제 신청'}</p>
                <p className="mt-1 text-sm font-semibold text-[#0871da]">접수 완료</p>
                <dl className="mt-4 space-y-2 text-sm text-[#545d65]">
                  <div className="flex flex-wrap justify-between gap-x-3">
                    <dt>피해 거래</dt>
                    <dd>{selected.summary.transactionCount}건 · {won(selected.summary.total)}</dd>
                  </div>
                  <div className="flex justify-between gap-3">
                    <dt>제출 서류</dt>
                    <dd>{selected.summary.documentCount}건</dd>
                  </div>
                </dl>
              </div>
            ) : selected ? (
              <div className={card}>
                <p className="font-bold">접수 완료</p>
                <p className="mt-1 text-sm text-[#545d65]">이전 신청에는 신청 일시와 상세 내역이 저장되지 않았어요.</p>
              </div>
            ) : null}
          </div>
        </section>
      </div>
    </ScreenLayout>
  )
}
