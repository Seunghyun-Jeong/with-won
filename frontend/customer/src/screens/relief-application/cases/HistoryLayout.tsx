import type { ReactNode } from 'react'
import { applicationProcedures, displayReceiptNumber, procedureNames } from '@/application'
import { ScreenLayout } from '@/components/ScreenLayout'
import { Icon } from '@/components/ui'
import { applicationButton } from '../application/ApplicationStepLayout'
import { caseDate, hasSubmittedProcedure, type ReliefCase } from './caseHistory'

const focus = 'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0]'
export const historyCard = 'rounded-[14px] border border-[#cfdfed] bg-white p-4'
export const historyCopy = 'text-sm leading-relaxed break-keep text-[#545d65]'
export const historySubheading = 'text-base font-bold text-[#30363a]'
export const historySecondary = `min-h-12 w-full rounded-xl border border-[#c3d7eb] bg-white px-4 py-3 text-sm font-bold text-[#0864ba] hover:bg-[#edf5fd] ${focus}`

export function HistoryButton({
  children,
  onClick,
  disabled,
}: {
  children: ReactNode
  onClick: () => void
  disabled?: boolean
}) {
  return (
    <button type="button" className={applicationButton} onClick={onClick} disabled={disabled}>
      {children}
    </button>
  )
}

export function HistoryLayout({
  title,
  heading,
  description,
  onBack,
  footer,
  children,
}: {
  title: string
  heading: string
  description?: string
  onBack: () => void
  footer?: ReactNode
  children: ReactNode
}) {
  return (
    <ScreenLayout variant="menu" title={title} onBack={onBack} footer={footer}>
      <div className="space-y-4 px-5 pt-6 pb-8 min-[390px]:px-6">
        <div className="space-y-2">
          <h2 className="text-[25px] leading-snug font-extrabold tracking-[-0.025em] break-keep">
            {heading}
          </h2>
          {description && <p className={historyCopy}>{description}</p>}
        </div>
        {children}
      </div>
    </ScreenLayout>
  )
}

export function HistoryFacts({ rows }: { rows: readonly (readonly [string, ReactNode])[] }) {
  return (
    <dl className="grid gap-2.5 text-sm">
      {rows.map(([label, value]) => (
        <div key={label} className="grid grid-cols-[auto_minmax(0,1fr)] items-baseline gap-x-3">
          <dt className="text-[#545d65]">{label}</dt>
          <dd className="min-w-0 text-right font-semibold text-[#30363a] [overflow-wrap:anywhere]">
            {value}
          </dd>
        </div>
      ))}
    </dl>
  )
}

export function CaseFacts({
  item,
  className = 'bg-[#f4f7f9]',
}: {
  item: ReliefCase
  className?: string
}) {
  const types = applicationProcedures
    .filter((procedure) => hasSubmittedProcedure(item, procedure))
    .map((procedure) => procedureNames[procedure])
  return (
    <div className={`rounded-xl p-4 ${className}`}>
      <HistoryFacts
        rows={[
          ['접수번호', displayReceiptNumber(item.id)],
          ['신청일', caseDate(item.submittedAt)],
          ['신청 유형', types.join(' · ') || '미기록'],
        ]}
      />
    </div>
  )
}

export function HistoryLink({
  title,
  detail,
  action = '보기',
  onClick,
}: {
  title: string
  detail?: ReactNode
  action?: string
  onClick: () => void
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={`${historyCard} ${focus} flex min-h-16 w-full items-center justify-between gap-3 text-left hover:border-[#8ab4dc] hover:bg-[#f9fcff]`}
    >
      <span className="min-w-0">
        <span className="block text-[15px] font-bold break-keep [overflow-wrap:anywhere]">{title}</span>
        {detail && (
          <span className="mt-1 block text-[13px] leading-relaxed break-keep text-[#545d65] [overflow-wrap:anywhere]">
            {detail}
          </span>
        )}
      </span>
      <span
        aria-hidden="true"
        className="flex shrink-0 items-center gap-0.5 text-[13px] font-bold text-[#0864ba]"
      >
        {action}
        <Icon name="arrow" size={14} />
      </span>
    </button>
  )
}

const noticeColors = {
  info: 'border-[#d4e5f7] bg-[#eff6fd] text-[#0864ba]',
  warning: 'border-[#f2d6b1] bg-[#fff7eb] text-[#935008]',
  error: 'border-[#f0cac6] bg-[#fff4f3] text-[#a6372f]',
} as const

export function HistoryNotice({
  title,
  children,
  tone = 'info',
}: {
  title: string
  children: ReactNode
  tone?: keyof typeof noticeColors
}) {
  return (
    <section className={`space-y-2 rounded-xl border p-4 ${noticeColors[tone]}`}>
      <h3 className="text-sm font-bold break-keep">{title}</h3>
      <div className={historyCopy}>{children}</div>
    </section>
  )
}
