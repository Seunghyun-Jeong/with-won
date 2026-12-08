import type { ReactNode } from 'react'
import * as Checkbox from '@radix-ui/react-checkbox'

export const button =
  'min-h-13 w-full rounded-[14px] bg-[#0636a5] px-5 py-3.5 text-base font-bold text-white transition hover:bg-[#00267c] disabled:bg-[#e1eaf5] disabled:text-[#425b78] focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#003cbd]'

export const secondary =
  'min-h-12 rounded-xl border border-[#cadcf5] bg-white px-4 py-2.5 text-sm font-bold text-[#003bb5] hover:bg-blue-50 focus-visible:outline-2 focus-visible:outline-[#003bb5]'

// 앱 틀(App.tsx의 폭 420px, 높이 840px) 아래쪽에 붙는 창. 브라우저 화면이 아니라 앱 틀 기준으로 맞춘다.
export const bottomSheet = 'fixed top-[min(100dvh,840px)] left-1/2 z-50 max-h-[85dvh] w-full max-w-[420px] -translate-x-1/2 -translate-y-full overflow-y-auto rounded-t-[26px] bg-white shadow-xl'
export const panel = 'rounded-[18px] border border-[#cdddf5] bg-white p-4'

export const field =
  'mt-2 min-h-11 min-w-0 max-w-full w-full rounded-xl border border-[#b8ceee] bg-white px-3 py-3 text-base font-normal text-[#345071] outline-none focus:ring-2 focus:ring-blue-600'

export function Icon({ name, size = 22 }: { name: string; size?: number }) {
  const paths: Record<string, ReactNode> = {
    back: <path d="m14 5-7 7 7 7" />,
    arrow: <path d="m9 5 7 7-7 7" />,
    up: <path d="M12 20V5m-6 6 6-6 6 6" />,
    check: <path d="m5 12 4 4L19 6" />,
    clock: <><circle cx="12" cy="12" r="9" /><path d="M12 7v5l4 2" /></>,
    file: (
      <>
        <path d="M6 3h8l4 4v14H6zM14 3v5h4M9 12h6M9 16h6" />
      </>
    ),
    editFile: <path d="M11 20H5V4h12v6M8 8h6m-6 4h3m2 8 1-4 5-5 3 3-5 5-4 1Z" />,
    mail: <path d="M3 5h18v14H3zM3 6l9 7 9-7" />,
    grid: (
      <>
        <rect x="3" y="3" width="7" height="7" rx="1.5" />
        <rect x="14" y="3" width="7" height="7" rx="1.5" />
        <rect x="3" y="14" width="7" height="7" rx="1.5" />
        <rect x="14" y="14" width="7" height="7" rx="1.5" />
      </>
    ),
    user: (
      <>
        <circle cx="12" cy="7" r="4" />
        <path d="M4 22v-3a8 8 0 0 1 16 0v3" />
      </>
    ),
    shield: (
      <>
        <path
          d="M12 2.2c2.1 1.5 4.8 2.4 7.8 3.1v6.4c0 4.6-3 8.4-7.8 10.9-4.8-2.5-7.8-6.3-7.8-10.9V5.3c3-.7 5.7-1.6 7.8-3.1Z"
          fill="white"
        />
        <path d="m8.5 12.4 2.7 2.7 4.4-4.8" />
      </>
    ),
    plus: <path d="M12 5v14M5 12h14" />,
    close: <path d="m6 6 12 12M18 6 6 18" />,
    pin: <path d="m16 3 5 5-3 2-2 4v3l-1 1-4-4-6 6m6-6-4-4 1-1h3l3-3 2-3Z" />,
    chat: (
      <>
        <path d="M20.4 12.2a8.9 8.9 0 0 1-1.2 4.5l.9 4.1-4.4-1.1a8.9 8.9 0 1 1-3.9-16.8" />
        <path d="M7.8 11.9h.2m3.5 0h.2" />
      </>
    ),
    wallet: (
      <>
        <path d="M4 7V4h14M4 7h15a2 2 0 0 1 2 2v11H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2Z" />
        <circle cx="17" cy="13" r=".7" />
      </>
    ),
    bell: (
      <>
        <path d="M5 10a7 7 0 0 1 14 0c0 7 3 7 3 8H2c0-1 3-1 3-8ZM9 22h6" />
      </>
    ),
    menu: <path d="M3 5h18M3 12h18M3 19h18" />,
    home: (
      <>
        <path d="m3 9 9-7 9 7v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z" />
        <circle cx="12" cy="13" r="1" />
      </>
    ),
    bag: (
      <>
        <rect x="3" y="3" width="18" height="19" rx="3" />
        <path d="M8 6v2a4 4 0 0 0 8 0V6" />
      </>
    ),
    chart: (
      <>
        <path d="M12 2v10h10M9 3a10 10 0 1 0 12 12" />
      </>
    ),
    stock: (
      <>
        <rect x="2" y="2" width="20" height="20" rx="3" />
        <path d="m5 16 5-6 4 3 5-6" />
      </>
    ),
    gift: (
      <>
        <path d="M3 21 5 9a7 7 0 0 1 14 0l2 12M8 2 7 0M16 2l1-2M8 14q4 5 8 0" />
        <path d="M9 10h.1M15 10h.1" />
      </>
    ),
    copy: (
      <>
        <rect x="8" y="8" width="11" height="13" rx="1.5" />
        <path d="M5 16H3V3h11v2" />
      </>
    ),
    gear: (
      <>
        <path d="m9 2-1 3-3 1-3 3 2 3-1 4 4 1 2 4h5l2-4 4-1-1-4 2-3-3-3-3-1-1-3Z" />
        <circle cx="11.5" cy="11.5" r="3" />
      </>
    ),
  }
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      strokeLinecap="round"
      strokeLinejoin="round"
      className="h-auto shrink-0"
      aria-hidden="true"
    >
      {paths[name] || paths.file}
    </svg>
  )
}

export function Card({
  title,
  children,
  onClick,
  badge,
}: {
  title: string
  children?: ReactNode
  onClick?: () => void
  badge?: string
}) {
  const content = (
    <>
      <div className="flex items-center justify-between gap-3">
        <h3 className="font-bold">{title}</h3>
        {badge ? (
          <span
            className={`shrink-0 rounded-lg px-2.5 py-1 text-xs font-bold ${badge.includes('완료') ? 'bg-[#e2f5ec] text-[#00664d]' : badge.includes('대기') || badge === '미등록' ? 'bg-[#fff1d8] text-[#815200]' : 'bg-[#e9f2ff] text-[#003bb5]'}`}
          >
            {badge}
          </span>
        ) : onClick ? (
          <span className="text-[#003bb5]">
            <Icon name="arrow" size={18} />
          </span>
        ) : null}
      </div>
      {children && <div className="mt-1.5 text-sm leading-relaxed text-[#345071]">{children}</div>}
    </>
  )
  return onClick ? (
    <button
      onClick={onClick}
      className={`${panel} min-h-16 w-full text-left transition hover:border-[#6497e0] focus-visible:ring-2 focus-visible:ring-blue-600`}
    >
      {content}
    </button>
  ) : (
    <section className={panel}>{content}</section>
  )
}

export function Notice({
  title,
  children,
  cyan = false,
}: {
  title?: string
  children: ReactNode
  cyan?: boolean
}) {
  return (
    <aside
      className={`rounded-[17px] p-4 text-sm leading-relaxed text-[#294c77] ${cyan ? 'border border-[#b9e9f2] bg-[#e2f7fc]' : 'bg-[#e9f2ff]'}`}
    >
      {title && <h3 className="mb-1 font-bold">{title}</h3>}
      {children}
    </aside>
  )
}

export function CheckCard({
  title,
  children,
  checked,
  onChange,
  disabled,
}: {
  title: string
  children?: ReactNode
  checked: boolean
  onChange: () => void
  disabled?: boolean
}) {
  return (
    <div
      className={`${panel} flex items-start gap-3 ${disabled ? '!bg-[#e7edf5]' : checked ? '!border-[#649be5]' : ''}`}
    >
      <Checkbox.Root
        checked={checked}
        onCheckedChange={onChange}
        disabled={disabled}
        aria-label={title}
        className="flex h-11 w-7 shrink-0 items-start justify-center pt-0.5 focus-visible:outline-2 focus-visible:outline-blue-600"
      >
        <span
          className={`flex h-[23px] w-[23px] items-center justify-center rounded-md border ${checked ? 'border-[#0636a5] bg-[#0636a5] text-white' : 'border-[#a7c4ec] bg-white'}`}
        >
          <Checkbox.Indicator>
            <Icon name="check" size={18} />
          </Checkbox.Indicator>
        </span>
      </Checkbox.Root>
      <div className="min-w-0 flex-1">
        <button disabled={disabled} onClick={onChange} className="min-h-6 text-left font-bold">
          {title}
        </button>
        {children && <div className="mt-1 text-sm leading-relaxed text-[#345071]">{children}</div>}
      </div>
    </div>
  )
}

export function Timeline({ title, status }: { title: string; status: string }) {
  const current =
    status.includes('완료') && !status.includes('접수') ? 2 : status.includes('접수') ? 0 : 1
  return (
    <Card title={title} badge={status}>
      <div className="mt-3 rounded-xl bg-[#edf7fe] px-5 pb-3 pt-6">
        <div className="relative flex justify-between">
          <div className="absolute left-1 right-1 top-1.5 h-0.5 bg-[#b8d2e7]" />
          {['접수', '심사', '결과'].map((name, i) => (
            <div
              key={name}
              className={`relative flex flex-col items-center gap-2 text-sm ${i === current ? 'font-bold text-[#003bb5]' : 'text-[#345071]'}`}
            >
              <span
                className={`h-3.5 w-3.5 rounded-full border ${i <= current ? 'border-[#0636a5] bg-[#0636a5]' : 'border-[#82a9cc] bg-white'}`}
              />
              {name}
            </div>
          ))}
        </div>
      </div>
      <p className="mt-2 text-xs">11.25 접수{status.includes('보완') ? ' · 12.04까지 제출' : ''}</p>
    </Card>
  )
}

export function Heading({ title, description }: { title: string; description?: string }) {
  return (
    <div className="mb-5">
      <h2 className="break-words text-[clamp(24px,6.4vw,27px)] font-bold leading-[1.4] tracking-[-1px]">
        {title}
      </h2>
      {description && (
        <p className="mt-2 text-base leading-relaxed text-[#3b5678]">{description}</p>
      )}
    </div>
  )
}
