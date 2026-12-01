import { useEffect, useRef, type ReactNode } from 'react'
import { steps } from '@/application'
import { ScreenLayout } from '@/components/ScreenLayout'
import { Icon } from '@/components/ui'

export const applicationButton =
  'min-h-13 w-full rounded-[14px] bg-[#1975ce] px-4 py-3 text-base font-bold text-white hover:bg-[#1365b6] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0] disabled:bg-[#c5def8] disabled:text-[#496989]'

type ApplicationStepLayoutProps = {
  step: number
  title: string
  footer: ReactNode
  onBack?: () => void
  onExit?: () => void
  children: ReactNode
}

export function ApplicationStepLayout({
  step,
  title,
  footer,
  onBack,
  onExit,
  children,
}: ApplicationStepLayoutProps) {
  const content = useRef<HTMLElement>(null)
  const heading = useRef<HTMLHeadingElement>(null)

  useEffect(() => {
    if (step === 1) return
    content.current?.scrollTo({ top: 0 })
    heading.current?.focus({ preventScroll: true })
  }, [step])

  return (
    <ScreenLayout
      title="비대면 피해구제 서류제출"
      variant="menu"
      mainRef={content}
      onBack={onBack}
      headerAction={
        onExit && (
          <button
            type="button"
            aria-label="나가기"
            className="absolute right-2 grid size-11 place-items-center rounded-xl hover:bg-[#f4f5f7] focus-visible:ring-2 focus-visible:ring-blue-600"
            onClick={onExit}
          >
            <Icon name="close" size={22} />
          </button>
        )
      }
      footer={footer}
    >
      <div className="px-5 pt-5 pb-8 min-[390px]:px-6">
        <div className="flex items-center gap-2.5">
          <p
            aria-hidden="true"
            className="shrink-0 text-sm font-bold tabular-nums text-[#424b53]"
          >
            {String(step).padStart(2, '0')} <span className="text-[#68727b]">/ {steps.length}</span>
          </p>
          <progress
            aria-label="피해구제 신청 진행률"
            aria-valuetext={`${steps.length}단계 중 ${step}단계`}
            value={step}
            max={steps.length}
            className="h-1.5 min-w-0 flex-1 appearance-none overflow-hidden rounded-full bg-[#d5e8fb] [&::-moz-progress-bar]:rounded-full [&::-moz-progress-bar]:bg-[#1975ce] [&::-webkit-progress-bar]:bg-[#d5e8fb] [&::-webkit-progress-value]:rounded-full [&::-webkit-progress-value]:bg-[#1975ce]"
          />
        </div>
        <h2
          ref={heading}
          tabIndex={-1}
          className="mt-8 mb-8 text-[25px] leading-snug font-extrabold tracking-[-0.025em] break-keep outline-none"
        >
          {title}
        </h2>
        {children}
      </div>
    </ScreenLayout>
  )
}
