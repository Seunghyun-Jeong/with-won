import { useEffect, useRef, type ReactNode, type Ref, type UIEventHandler } from 'react'
import { useNavigation } from '../navigation'
import { Icon } from './ui'

type ScreenLayoutProps = {
  title?: string
  onTitleClick?: () => void
  largeTitle?: boolean
  variant?: 'home' | 'menu' | 'submission'
  onBack?: () => void
  backDisabled?: boolean
  backIcon?: ReactNode
  headerAction?: ReactNode
  footer?: ReactNode
  mainRef?: Ref<HTMLElement>
  onMainScroll?: UIEventHandler<HTMLElement>
  hideScrollbar?: boolean
  children: ReactNode
}

export function WithWonLogo() {
  return (
    <div className="inline-flex items-center gap-1 text-[23px] leading-none font-extrabold tracking-[-1.1px] text-[#082ca5]">
      <span className="relative h-7 w-[42px]" aria-hidden="true">
        <span className="absolute top-[2px] left-0 h-6 w-9 rounded-full bg-gradient-to-r from-[#01c5ea] to-[#a7eff9]" />
        <span className="absolute top-[2px] left-2 h-6 w-6 rounded-full bg-[#71ddf5]/75" />
        <span className="absolute right-0 h-7 w-7 rounded-full bg-[#082ca5]" />
      </span>
      WithWon
    </div>
  )
}

export function ScreenLayout({
  title,
  onTitleClick,
  largeTitle,
  variant,
  onBack,
  backDisabled,
  backIcon,
  headerAction,
  footer,
  mainRef,
  onMainScroll,
  hideScrollbar,
  children,
}: ScreenLayoutProps) {
  const { back } = useNavigation()
  const screenRef = useRef<HTMLDivElement>(null)
  const isHome = variant === 'home'
  const isMenu = variant === 'menu'
  const isSubmission = variant === 'submission'
  const scrollbar = hideScrollbar
    ? '[scrollbar-width:none] [&::-webkit-scrollbar]:hidden'
    : '[scrollbar-color:#8798a8_#e8edf2] [scrollbar-gutter:stable] [scrollbar-width:thin]'
  const mainSpacing = isHome
    ? 'px-[17px] pt-[env(safe-area-inset-top)] pb-6'
    : isSubmission
      ? 'px-[clamp(16px,5.5vw,23px)] pt-6 pb-6'
      : isMenu
        ? 'pb-[env(safe-area-inset-bottom)]'
        : 'px-5 pt-6 pb-6 min-[390px]:px-6'

  useEffect(() => {
    screenRef.current?.querySelector('h1')?.focus({ preventScroll: true })
  }, [])

  const surface = isSubmission || isMenu
    ? 'bg-white text-[#30363a]'
    : isHome
      ? 'bg-[linear-gradient(180deg,#f0f1f4_0px,#e1f3ff_220px,#eaf7ff_440px,#ffffff_600px)]'
      : 'bg-[#f3f7ff]'

  return (
    <div
      ref={screenRef}
      className={`flex h-full w-full flex-col overflow-hidden shadow-[0_0_0_1px_#dce5f0] ${surface}`}
    >
      {!isHome && (
        <header
          className={`relative z-20 shrink-0 border-b bg-inherit pt-[env(safe-area-inset-top)] ${isMenu || isSubmission ? 'border-[#edf0f2]' : 'border-[#cdddf5]'}`}
        >
          <div
            className={`relative mx-auto flex items-center ${onTitleClick ? 'justify-start' : 'justify-center'} ${isMenu ? 'h-16 px-13' : isSubmission ? 'h-14 px-16' : 'h-16 px-16'}`}
          >
            <button
              type="button"
              aria-label="이전 화면"
              onClick={onBack ?? back}
              disabled={backDisabled}
              className={`absolute flex size-11 items-center justify-center rounded-xl focus-visible:ring-2 focus-visible:ring-blue-600 disabled:opacity-50 ${isSubmission ? 'left-[clamp(8px,3vw,13px)]' : 'left-2'}`}
            >
              {backIcon ?? <Icon name="back" size={21} />}
            </button>
            {isSubmission ? (
              <WithWonLogo />
            ) : (
              <h1
                tabIndex={-1}
                className={`min-w-0 font-bold outline-none ${onTitleClick ? (largeTitle ? 'text-2xl leading-tight' : 'text-xl') : `text-center ${largeTitle ? 'text-xl leading-tight break-keep' : 'text-base'}`}`}
              >
                {onTitleClick ? (
                  <button type="button" onClick={onTitleClick} className="block min-h-11 max-w-full truncate rounded-sm text-left underline underline-offset-4 focus-visible:outline-2 focus-visible:outline-offset-4" title={title}>
                    {title}
                  </button>
                ) : title}
              </h1>
            )}
            {headerAction}
          </div>
        </header>
      )}
      <main
        ref={mainRef}
        onScroll={onMainScroll}
        tabIndex={0}
        className={`mx-auto min-h-0 w-full min-w-0 flex-1 overflow-x-hidden overflow-y-scroll overscroll-y-contain focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-blue-600 ${scrollbar} ${mainSpacing}`}
      >
        {children}
      </main>
      {isHome ? (
        footer
      ) : (
        footer && (
          <footer
            className={`relative z-20 shrink-0 border-t bg-white ${isSubmission ? 'border-[#edf0f2] px-[clamp(16px,5.5vw,23px)] pt-3 pb-[max(8px,env(safe-area-inset-bottom))]' : 'border-[#cdddf5] px-5 pt-3 pb-[calc(12px+env(safe-area-inset-bottom))] min-[390px]:px-6'}`}
          >
            {footer}
          </footer>
        )
      )}
    </div>
  )
}
