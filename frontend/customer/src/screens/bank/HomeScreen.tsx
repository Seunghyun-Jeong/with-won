import { useEffect, useRef, useState } from 'react'
import { won } from '@/application'
import { ScreenLayout } from '@/components/ScreenLayout'
import { Icon } from '@/components/ui'
import { useNavigation } from '@/navigation'
import accountCard from './AccountCard.module.scss'
import { bankLogoPath, copyAccountNumber, stoppedAccount, type DemoAccount } from './demoAccounts'
import { HomeNotices } from './HomeNotices'

type HomeScreenProps = {
  easy: boolean
  signedIn: boolean
  checkingSession: boolean
  setEasy: (easy: boolean) => void
  balanceHidden: boolean
  setBalanceHidden: (hidden: boolean) => void
  notify: (message: string) => void
  realAccount?: DemoAccount | null
  accountMessage?: string
  onAccountRetry?: () => void
  onNotifications?: () => void
  hasUnreadNotifications?: boolean
}

export function HomeScreen({ easy, signedIn, checkingSession, setEasy, balanceHidden, setBalanceHidden, notify,
  realAccount, accountMessage, onAccountRetry, onNotifications, hasUnreadNotifications }: HomeScreenProps) {
  const { go } = useNavigation()
  const account = realAccount === undefined ? stoppedAccount : realAccount
  const onApply = () => go(signedIn ? 'applicationStart' : 'reliefSubmission')
  const onHistory = () => go('submissionHistory')
  const onAccounts = () => go('allAccounts')
  const [notice, setNotice] = useState(true)
  const homeContent = useRef<HTMLElement>(null)
  const noticeButton = useRef<HTMLButtonElement>(null)
  const [slide, setSlide] = useState(1)
  const [paused, setPaused] = useState(true)

  const promotions = [
    ['우리의 일상을 더 가볍게', '우리 WON 생활 혜택', '매일 만나는 새로운 혜택'],
    ['지금이 청약가입 타이밍', '100% 당첨 이벤트', '올겨울 청약 Green Green'],
    ['금융도 안심이 필요하니까', 'WithWon과 함께해요', '보이스피싱 피해구제 서비스'],
    ['나의 꾸준한 저축습관', '오늘부터 차곡차곡', '우리와 함께 시작해 보세요'],
  ]
  useEffect(() => {
    if (signedIn && !paused) {
      const timer = setInterval(() => setSlide((s) => (s + 1) % promotions.length), 5000)
      return () => clearInterval(timer)
    }
  }, [paused, signedIn])
  const textSize = easy
    ? {
        small: 'text-base',
        body: 'text-lg leading-snug',
        banner: 'text-[19px] leading-snug',
        heading: 'text-[22px] leading-snug',
        promotion: 'text-[21px] leading-snug',
      }
    : {
        small: 'text-xs',
        body: 'text-sm',
        banner: 'text-[15px]',
        heading: 'text-lg',
        promotion: 'text-[17px] leading-6',
      }
  const control = `flex min-h-11 min-w-9 items-center justify-center rounded-xl focus-visible:ring-2 focus-visible:ring-blue-600 ${easy ? 'px-1 text-[22px] leading-tight font-bold whitespace-nowrap min-[380px]:px-1.5' : 'min-[360px]:min-w-11'}`
  const toggleSpacing = easy ? 'min-[380px]:px-2.5' : 'min-[360px]:px-2.5'
  return (
    <ScreenLayout
      variant="home"
      mainRef={homeContent}
      footer={
        <nav
          aria-label="은행 홈 메뉴"
          className="w-full shrink-0 bg-[#f0f1f4]/95 pb-[env(safe-area-inset-bottom)] backdrop-blur-md"
        >
          <div className="mx-auto flex justify-around px-2 py-2">
            {[
              ['bag', '상품'],
              ['chart', '자산·소비'],
              ['home', '홈'],
              ['stock', '주식'],
              ['gift', '혜택'],
            ].map(([icon, label]) => (
              <button
                key={label}
                disabled={label === '자산·소비' && !signedIn}
                onClick={() =>
                  label === '홈'
                    ? homeContent.current?.scrollTo({
                        top: 0,
                        behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches
                          ? 'instant'
                          : 'smooth',
                      })
                    : notify(`${label} 메뉴는 은행 홈 디자인 미리보기예요.`)
                }
                aria-current={label === '홈' ? 'page' : undefined}
                className={`flex min-h-16 min-w-0 flex-1 flex-col items-center justify-center gap-1 rounded-xl text-center focus-visible:ring-2 focus-visible:ring-blue-600 ${textSize.small} ${label === '홈' ? 'font-bold text-[#008df7]' : 'text-[#414c54]'}`}
              >
                <span className={label === '홈' ? 'rounded-lg bg-[#008df7] p-1 text-white' : 'p-1'}>
                  <Icon name={icon} size={24} />
                </span>
                {label}
              </button>
            ))}
          </div>
        </nav>
      }
    >
      <div className={`text-[#30363a] ${easy ? '[--home-text-increase:4px]' : ''}`}>
        <div className={`flex min-h-[76px] items-center justify-between ${easy ? 'flex-wrap gap-1' : 'gap-2'}`}>
          <div className={`flex shrink-0 rounded-full bg-[#7d858b] p-0.5 font-bold ${textSize.body}`}>
            <button
              aria-pressed={!easy}
              onClick={() => setEasy(false)}
              className={`min-h-9 rounded-full px-1.5 ${toggleSpacing} ${!easy ? 'bg-white text-[#30363a] shadow-sm' : 'text-white'}`}
            >
              {easy ? '일반' : '일반홈'}
            </button>
            <button
              aria-pressed={easy}
              onClick={() => setEasy(true)}
              className={`min-h-9 rounded-full px-1.5 ${toggleSpacing} ${easy ? 'bg-white text-[#30363a] shadow-sm' : 'text-white'}`}
            >
              {easy ? '쉬운홈' : '쉬운'}
            </button>
          </div>
          <div className={`flex items-center gap-0.5 ${easy ? 'ml-auto' : ''}`}>
            {!easy && signedIn && (
              <button aria-label="내 지갑" className={control} onClick={onAccounts}>
                <Icon name="wallet" size={26} />
              </button>
            )}
            <button
              aria-label={easy ? undefined : '상담'}
              disabled={easy}
              className={`${control} disabled:cursor-default disabled:opacity-45`}
              onClick={() => notify('상담은 이 미리보기에서 제공되지 않아요.')}
            >
              {easy ? (
                'AI챗봇'
              ) : (
                <span className="relative" aria-hidden="true">
                  <Icon name="chat" size={27} />
                  <span className="absolute -top-0.5 -right-0.5 size-3.5 bg-linear-to-br from-[#39b8f7] via-[#5752eb] to-[#a545dd] [clip-path:polygon(50%_0%,66%_32%,100%_50%,66%_66%,50%_100%,33%_66%,0%_50%,33%_33%)]" />
                </span>
              )}
            </button>
            <button
              ref={noticeButton}
              aria-label={easy ? undefined : hasUnreadNotifications ? '알림 확인, 읽지 않은 알림 있음' : '알림 확인'}
              aria-expanded={onNotifications ? undefined : notice}
              aria-controls={onNotifications ? undefined : 'home-notices'}
              className={`${control} relative`}
              onClick={onNotifications ?? (() => setNotice((n) => !n))}
            >
              {easy ? (
                hasUnreadNotifications ? '알림 •' : '알림'
              ) : (
                <>
                  <Icon name="bell" size={25} />
                  {(!onNotifications || hasUnreadNotifications) && <span className="absolute right-1 top-2 h-1.5 w-1.5 rounded-full bg-red-500" />}
                </>
              )}
            </button>
            <button aria-label={easy ? undefined : '전체 메뉴'} className={control} onClick={() => go('menu')}>
              {easy ? '메뉴' : <Icon name="menu" size={26} />}
            </button>
          </div>
        </div>
        <div className={`relative grid grid-cols-1 pt-1 ${easy ? 'min-h-[224px]' : ''}`}>
          <div id="home-notices" className="z-10 col-start-1 row-start-1 min-w-0 self-start">
            {notice && (
              <HomeNotices
                key={signedIn ? 'customer' : 'guest'}
                signedIn={signedIn}
                onApply={onApply}
                onClose={() => {
                  setNotice(false)
                  noticeButton.current?.focus()
                }}
              />
            )}
          </div>
          <div className="col-start-1 row-start-1 -mx-[17px]">
            <img
              src="/home-holiday.png"
              alt=""
              width={1536}
              height={1024}
              className="block h-auto w-full"
            />
          </div>
          {signedIn && <div className={`absolute inset-x-0 bottom-4 z-10 flex items-center justify-between gap-2 font-semibold text-[#626e78] ${textSize.body}`}>
            <button
              type="button"
              disabled
              className="flex min-h-9 cursor-default items-center gap-1 rounded-full bg-white px-2.5 shadow-sm"
            >
              <Icon name="gear" size={18} />
              홈계좌설정
            </button>
            <button
              type="button"
              role="switch"
              aria-checked={balanceHidden}
              onClick={() => setBalanceHidden(!balanceHidden)}
              className="flex min-h-9 items-center gap-1 rounded-full bg-white px-2.5 shadow-sm"
            >
              잔액숨김
              <span
                className={`flex h-[19px] w-8 items-center rounded-full p-0.5 ${balanceHidden ? 'justify-end bg-[#087ff0]' : 'justify-start bg-[#818a92]'}`}
              >
                <span className="h-[15px] w-[15px] rounded-full bg-white" />
              </span>
            </button>
          </div>}
        </div>
        {signedIn ? <>
        <section className="relative -mt-2 overflow-hidden rounded-[20px] bg-white">
          {account ? <div className={`${accountCard.body} ${easy ? accountCard.easy : ''}`}>
            <div className={accountCard.header}>
              <img
                src={bankLogoPath}
                alt="우리은행"
                width={44}
                height={44}
                className={accountCard.logo}
              />
              <h2 className={`${accountCard.title} ${easy ? 'text-xl min-[360px]:text-[22px]' : 'text-lg'}`}>
                {account.title}
              </h2>
              {account.status && <span className={accountCard.badge}>{account.status}</span>}
              <button
                type="button"
                aria-label="계좌 메뉴"
                disabled
                className={accountCard.menu}
              >
                ⋮
              </button>
            </div>
            <div className={accountCard.number}>
              <span>{account.number}</span>
              <button
                type="button"
                aria-label="계좌번호 복사"
                className={accountCard.copy}
                onClick={() => copyAccountNumber(account.number, notify)}
              >
                <Icon name="copy" size={18} />
              </button>
            </div>
            <div className={accountCard.balance}>
              <p className={balanceHidden ? accountCard.hiddenBalance : accountCard.visibleBalance}>
                {balanceHidden ? '잔액 숨김' : won(account.balance)}
              </p>
              <button type="button" disabled className={accountCard.transfer}>
                이체
              </button>
            </div>
          </div> : <div className="p-4 text-sm" role="status">
            {accountMessage}
            {onAccountRetry && <button type="button" className="ml-2 min-h-11 font-semibold underline" onClick={onAccountRetry}>다시 조회</button>}
          </div>}
          <button
            onClick={onApply}
            className={`flex min-h-11 w-full items-center justify-center gap-1 bg-gradient-to-r from-[#288cf6] to-[#2994fb] px-2 py-3 font-bold tracking-[-0.5px] text-white focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-white ${textSize.banner}`}
          >
            <span className="mr-1 text-xl" aria-hidden="true">
              ↪
            </span>
            <span className="break-keep">WithWon 보이스피싱 피해 구제 신청</span>
            <Icon name="arrow" size={17} />
          </button>
        </section>
        <button
          type="button"
          onClick={onAccounts}
          className={`mt-3 min-h-13 w-full rounded-xl border border-[#dedfe1] bg-white font-bold ${textSize.heading}`}
        >
          전체계좌보기
        </button>
        </> : (
          <button
            type="button"
            disabled={checkingSession}
            onClick={() => go('login')}
            className={`relative -mt-2 block min-h-14 w-full rounded-[16px] bg-[#167ce2] px-4 py-3 font-bold text-white hover:bg-[#116ac4] focus-visible:ring-2 focus-visible:ring-blue-600 focus-visible:ring-offset-2 disabled:bg-[#587b9e] ${textSize.heading}`}
          >
            {checkingSession ? '로그인 상태 확인 중' : '로그인'}
          </button>
        )}
        {signedIn && (
          <section aria-labelledby="recommended-services-title" className="mt-6">
            <h2 id="recommended-services-title" className={`mb-4 font-bold ${textSize.heading}`}>
              추천서비스
            </h2>
            <div className="grid grid-cols-2 gap-3">
              <button
                onClick={onApply}
                className={`rounded-2xl border border-[#cfe3fa] bg-[#edf5fd] p-4 text-left font-bold break-keep text-[#0b3a66] shadow-sm hover:bg-[#e2effc] focus-visible:ring-2 focus-visible:ring-blue-600 focus-visible:ring-offset-2 ${textSize.body}`}
              >
                보이스피싱 피해구제
                <small className={`mt-2 block font-normal text-[#24547f] ${textSize.small}`}>
                  WithWon 신청하기
                </small>
              </button>
              <button
                onClick={onHistory}
                className={`rounded-2xl border border-[#cfe3fa] bg-[#edf5fd] p-4 text-left font-bold break-keep text-[#0b3a66] shadow-sm hover:bg-[#e2effc] focus-visible:ring-2 focus-visible:ring-blue-600 focus-visible:ring-offset-2 ${textSize.body}`}
              >
                내 신청 내역
                <small className={`mt-2 block font-normal text-[#24547f] ${textSize.small}`}>
                  제출 내역 확인하기
                </small>
              </button>
            </div>
          </section>
        )}
        {signedIn && (
          <section className="relative mt-6 min-h-[132px] overflow-hidden rounded-[20px] bg-gradient-to-r from-[#cff4dc] to-[#e5f5e4] px-6 py-6">
            <button
              className="relative z-10 block max-w-[75%] text-left"
              onClick={
                slide === 2 ? onApply : () => notify('실제 이벤트 참여는 제공되지 않는 미리보기예요.')
              }
            >
              <h3 className={`font-bold ${textSize.promotion}`}>
                {promotions[slide][0]}
                <br />
                {promotions[slide][1]}
              </h3>
              <p className={`mt-2 text-[#536e60] ${textSize.body}`}>{promotions[slide][2]}</p>
            </button>
            <div className="absolute -right-1 top-5 h-24 w-28" aria-hidden="true">
              <div className="absolute left-4 top-0 h-20 w-20 rounded-full border-[3px] border-white/90 bg-[radial-gradient(circle_at_30%_25%,#fff_0%,#e7fcff_35%,#adcac1_100%)] shadow-lg">
                <span className="absolute bottom-3 left-5 h-8 w-5 -rotate-12 rounded-sm bg-[#f2aa41]" />
                <span className="absolute bottom-3 right-3 h-5 w-6 rotate-12 rounded bg-[#ed5d48]" />
                <span className="absolute left-7 top-5 h-3 w-3 rounded-full bg-[#ff7765]" />
              </div>
              <div className="absolute bottom-0 left-3 h-4 w-[86px] rounded-[50%] bg-gradient-to-b from-[#eef1f0] to-[#849691]" />
            </div>
            <div className="relative z-10 -mb-3 mt-2 flex justify-end gap-2">
              <div className={`flex h-7 items-center rounded-full bg-white px-1 text-[#55626d] ${textSize.body}`}>
                <button
                  aria-label="이전 이벤트"
                  onClick={() => setSlide((s) => (s + promotions.length - 1) % promotions.length)}
                  className="flex min-h-11 min-w-7 items-center justify-center"
                >
                  <Icon name="back" size={15} />
                </button>
                <span>
                  {slide + 1} / {promotions.length}
                </span>
                <button
                  aria-label="다음 이벤트"
                  onClick={() => setSlide((s) => (s + 1) % promotions.length)}
                  className="flex min-h-11 min-w-7 items-center justify-center"
                >
                  <Icon name="arrow" size={15} />
                </button>
              </div>
              <button
                aria-label={paused ? '이벤트 자동 재생' : '이벤트 일시 정지'}
                aria-pressed={!paused}
                onClick={() => setPaused((p) => !p)}
                className={`flex h-7 min-h-7 min-w-7 items-center justify-center rounded-full bg-white font-bold text-[#55626d] ${textSize.small}`}
              >
                {paused ? 'Ⅱ' : 'Ⅱ'}
              </button>
            </div>
          </section>
        )}
      </div>
    </ScreenLayout>
  )
}