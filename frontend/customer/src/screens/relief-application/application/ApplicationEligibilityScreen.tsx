import * as Dialog from '@radix-ui/react-dialog'
import { useState, type ReactNode } from 'react'
import { Icon } from '@/components/ui'
import { useNavigation } from '@/navigation'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'

type Answer = 'no' | 'yes'

const investmentNotice = (
  <>
    주식, 코인, 선물 거래 등 투자를 빙자한 사기를 당하신 경우, 제출해야 할 서류(대화내역, 거래내역,
    거래소 화면 등)가 많아{' '}
    <span className="font-semibold text-[#0871da]">영업점 방문을 통해서만 신청</span>할 수 있어요.
  </>
)

function EligibilityQuestion({
  question,
  answer,
  onAnswer,
}: {
  question: string
  answer?: Answer
  onAnswer: (answer: Answer) => void
}) {
  return (
    <fieldset>
      <legend className="text-[17px] leading-[1.55] font-semibold break-keep">{question}</legend>
      <div className="mt-4 grid grid-cols-2 gap-2.5">
        {(['no', 'yes'] as const).map((value) => (
          <button
            key={value}
            type="button"
            aria-pressed={answer === value}
            className="min-h-11 rounded-[10px] border-2 border-transparent bg-[#f0f1f3] px-3 py-2 text-base font-medium hover:bg-[#e9edf2] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0] aria-pressed:border-[#2086e7] aria-pressed:bg-[#edf5fd]"
            onClick={() => onAnswer(value)}
          >
            {value === 'yes' ? '네' : '아니요'}
          </button>
        ))}
      </div>
    </fieldset>
  )
}

export function ApplicationEligibilityScreen({ start, totalSteps, busy }: { start: () => void; totalSteps?: number; busy?: boolean }) {
  const { back, setModal } = useNavigation()
  const [paymentStop, setPaymentStop] = useState<Answer>()
  const [investment, setInvestment] = useState<Answer>()
  const [notice, setNotice] = useState<'investment' | 'submission'>()

  const closeNotice = () => {
    setNotice(undefined)
    if (notice === 'investment') back()
  }

  const warning: ReactNode =
    notice === 'investment' ? (
      investmentNotice
    ) : (
      <>
        피해구제 신청 후{' '}
        <span className="font-semibold text-[#0871da]">수정이나 취소는 영업점에서만</span>
        <br />
        할 수 있으니 이 점 꼭 확인 후 신청해주세요.
      </>
    )

  return (
    <ApplicationStepLayout
      step={1}
      totalSteps={totalSteps}
      title="신청 자격을 먼저 확인할게요"
      onExit={busy ? undefined : () => setModal('exit')}
      footer={
        <button
          type="button"
          className={applicationButton}
          disabled={paymentStop !== 'yes' || investment !== 'no'}
          onClick={() => setNotice('submission')}
        >
          다음
        </button>
      }
    >
      <EligibilityQuestion
        question="유선으로 피해계좌(우리은행) 또는 사기이용계좌(입금은행)에 지급정지를 요청하셨나요?"
        answer={paymentStop}
        onAnswer={(answer) => {
          setPaymentStop(answer)
          if (answer === 'no') setInvestment(undefined)
        }}
      />
      {paymentStop === 'no' && (
        <p role="status" className="mt-4 rounded-xl bg-[#f4f5f7] p-4 text-sm text-[#545d65]">
          지급정지를 요청한 뒤 다시 진행해 주세요.
        </p>
      )}
      {paymentStop === 'yes' && (
        <div className="mt-8 space-y-3">
          <EligibilityQuestion
            question="투자를 빙자한 사기 인가요?"
            answer={investment}
            onAnswer={(answer) => {
              setInvestment(answer)
              if (answer === 'yes') setNotice('investment')
            }}
          />
          <ul className="list-disc pl-5 text-sm leading-relaxed break-keep text-[#68727b]">
            <li>{investmentNotice}</li>
          </ul>
        </div>
      )}

      <Dialog.Root
        open={!!notice}
        onOpenChange={(open) => {
          if (!open) closeNotice()
        }}
      >
        <Dialog.Portal>
          <Dialog.Overlay className="fixed inset-0 z-40 bg-black/55" />
          <Dialog.Content className="fixed top-[min(100dvh,840px)] left-1/2 z-50 max-h-[85dvh] w-full max-w-[420px] -translate-x-1/2 -translate-y-full overflow-y-auto rounded-t-[26px] bg-white px-5 pt-12 pb-[max(20px,env(safe-area-inset-bottom))] text-[#30363a] shadow-xl">
            <Dialog.Close
              aria-label="닫기"
              className="absolute top-3 right-3 grid size-11 place-items-center rounded-xl hover:bg-[#f4f5f7] focus-visible:outline-2"
            >
              <Icon name="close" />
            </Dialog.Close>
            <span
              aria-hidden="true"
              className="mx-auto mb-5 grid size-13 place-items-center rounded-2xl bg-[#e5f2ff] text-3xl leading-none font-extrabold text-[#0871da]"
            >
              !
            </span>
            <Dialog.Title className="text-center text-xl font-extrabold">
              꼭 확인하세요!
            </Dialog.Title>
            <Dialog.Description className="mt-3 text-center text-[clamp(12px,3.6vw,15px)] leading-[1.7] break-keep text-[#545d65]">
              {warning}
            </Dialog.Description>
            {notice === 'submission' && (
              <div className="mt-5 flex items-start gap-3 rounded-xl bg-[#f4f5f7] p-4">
                <span
                  aria-hidden="true"
                  className="mt-0.5 grid size-4 shrink-0 place-items-center rounded-full bg-[#68727b] text-[10px] leading-none font-bold text-white"
                >
                  i
                </span>
                <p className="text-sm leading-relaxed break-keep">
                  <span className="font-semibold text-[#0871da]">
                    허위 피해구제 신청 시 관계 법령에 의한 처벌
                  </span>
                  을 받을 수 있으니 주의하세요.
                </p>
              </div>
            )}
            {notice === 'investment' ? (
              <Dialog.Close className={`${applicationButton} mt-6`}>확인</Dialog.Close>
            ) : (
              <button type="button" className={`${applicationButton} mt-6`} onClick={start}>
                확인 후 진행하기
              </button>
            )}
          </Dialog.Content>
        </Dialog.Portal>
      </Dialog.Root>
    </ApplicationStepLayout>
  )
}
