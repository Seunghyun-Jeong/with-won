import { useEffect, useRef, type ReactNode } from 'react'
import { steps } from '@/application'
import { ScreenLayout } from '@/components/ScreenLayout'
import { Icon } from '@/components/ui'

export const applicationButton =
  'min-h-13 w-full rounded-[14px] bg-[#1975ce] px-4 py-3 text-base font-bold text-white hover:bg-[#1365b6] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0] disabled:bg-[#c5def8] disabled:text-[#496989]'

type ApplicationStepLayoutProps = {
  step: number
  totalSteps?: number
  screenKey?: string
  compactHeading?: boolean
  title: string
  footer: ReactNode
  onBack?: () => void
  backDisabled?: boolean
  onExit?: () => void
  children: ReactNode
}

export function ApplicationStepLayout({
  step,
  totalSteps = steps.length,
  screenKey,
  compactHeading,
  title,
  footer,
  onBack,
  backDisabled,
  onExit,
  children,
}: ApplicationStepLayoutProps) {
  const content = useRef<HTMLElement>(null)
  const heading = useRef<HTMLHeadingElement>(null)
  const completed = step === totalSteps
  const documentStep = (compactHeading || step >= 8) && !completed

  useEffect(() => {
    if (step === 1) return
    content.current?.scrollTo({ top: 0 })
    heading.current?.focus({ preventScroll: true })
  }, [step, screenKey])

  return (
    <ScreenLayout
      title="비대면 피해구제 서류제출"
      variant="menu"
      mainRef={content}
      onBack={onBack}
      backDisabled={backDisabled}
      hideScrollbar={completed}
      backIcon={
        completed ? (
          <img
            src={`${import.meta.env.BASE_URL}images/history/application-back.svg`}
            width={21}
            height={21}
            alt=""
          />
        ) : undefined
      }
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
            className={`shrink-0 text-sm font-bold tabular-nums text-[#424b53] ${completed ? 'min-w-14 leading-[1.5]' : ''}`}
          >
            {String(step).padStart(2, '0')}{' '}
            <span className={completed ? undefined : 'text-[#68727b]'}>/ {String(totalSteps).padStart(2, '0')}</span>
          </p>
          <progress
            aria-label="피해구제 신청 진행률"
            aria-valuetext={`${totalSteps}단계 중 ${step}단계`}
            value={step}
            max={totalSteps}
            className="h-1.5 min-w-0 flex-1 appearance-none overflow-hidden rounded-full bg-[#d5e8fb] [&::-moz-progress-bar]:rounded-full [&::-moz-progress-bar]:bg-[#1975ce] [&::-webkit-progress-bar]:bg-[#d5e8fb] [&::-webkit-progress-value]:rounded-full [&::-webkit-progress-value]:bg-[#1975ce]"
          />
        </div>
        <h2
          ref={heading}
          tabIndex={-1}
          className={`text-[25px] break-keep outline-none ${documentStep ? 'mt-5 mb-4' : 'mt-8 mb-8'} ${completed ? 'leading-[1.37] font-bold' : 'leading-snug font-extrabold tracking-[-0.025em]'}`}
        >
          {title}
        </h2>
        {children}
      </div>
    </ScreenLayout>
  )
}
