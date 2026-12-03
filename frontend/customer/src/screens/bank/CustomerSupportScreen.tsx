import { useRef } from 'react'
import { ScreenLayout } from '@/components/ScreenLayout'
import { Icon } from '@/components/ui'
import { useNavigation } from '@/navigation'

const responseCenter = '보이스피싱 통합 대응센터'
const supportItems = ['고객센터', '분실신고', responseCenter, '금융소비자정보', '수어상담']

type CustomerSupportScreenProps = {
  easy: boolean
  customerName?: string
  notify: (message: string) => void
  responseCenterPinned: boolean
  setResponseCenterPinned: (pinned: boolean) => void
}

export function CustomerSupportScreen({
  easy,
  customerName,
  notify,
  responseCenterPinned,
  setResponseCenterPinned,
}: CustomerSupportScreenProps) {
  const { go, setModal } = useNavigation()
  const responseCenterButton = useRef<HTMLButtonElement>(null)
  const headingSize = easy ? 'text-[19px] leading-snug' : 'text-[15px]'
  const openResponseCenter = () => {
    if (!responseCenterPinned) setResponseCenterPinned(true)
    go('responseCenter')
  }

  return (
    <ScreenLayout
      title={customerName ? `${customerName}님` : '로그인해 주세요'}
      onTitleClick={() => go(customerName ? 'profile' : 'login')}
      variant="menu"
      largeTitle={easy}
      hideScrollbar
      headerAction={customerName && (
        <button
          type="button"
          className="ml-5 min-h-11 shrink-0 rounded-full border border-[#dae2ea] bg-[#f5f7fa] px-4 text-sm font-semibold text-[#354657] hover:bg-[#e3ebf5] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#2186e9]"
          onClick={() => setModal('logout')}
        >
          로그아웃
        </button>
      )}
    >
      {responseCenterPinned && (
        <section aria-labelledby="menu-favorites-title" className="border-b border-[#edf0f2] px-5 pt-6 pb-5 min-[390px]:px-6">
          <h2 id="menu-favorites-title" className={`font-bold text-[#69747d] ${headingSize}`}>
            최근/즐겨찾기
          </h2>
          <div className="mt-3 inline-flex max-w-full items-stretch rounded-full bg-[#eef2f7] text-[#354657]">
            <button
              type="button"
              className={`flex min-h-11 min-w-0 items-center gap-2 rounded-l-full py-1.5 pr-1 pl-3 text-left leading-snug font-semibold break-keep hover:bg-[#e3ebf5] focus-visible:outline-2 focus-visible:outline-[#2186e9] ${easy ? 'text-lg' : 'text-sm'}`}
              onClick={openResponseCenter}
            >
              <span className="shrink-0 text-[#56718d]"><Icon name="pin" size={17} /></span>
              {responseCenter}
            </button>
            <button
              type="button"
              aria-label={`${responseCenter} 고정 해제`}
              className="grid min-h-11 min-w-11 shrink-0 place-items-center rounded-r-full text-[#56718d] hover:bg-[#e3ebf5] focus-visible:outline-2 focus-visible:outline-[#2186e9]"
              onClick={() => {
                setResponseCenterPinned(false)
                responseCenterButton.current?.focus()
              }}
            >
              <Icon name="close" size={16} />
            </button>
          </div>
        </section>
      )}
      <nav aria-labelledby="customer-support-title" className="px-5 pt-6 min-[390px]:px-6">
        <h2
          id="customer-support-title"
          className={`flex items-center gap-2 font-bold text-[#69747d] ${headingSize}`}
        >
          <span
            aria-hidden="true"
            className="flex size-5 items-center justify-center rounded-md bg-[#ede9ff] text-sm text-[#6448c7]"
          >
            ?
          </span>
          고객지원
        </h2>
        <ul className="mt-2">
          {supportItems.map((item) => (
            <li key={item}>
              <button
                ref={item === responseCenter ? responseCenterButton : undefined}
                type="button"
                className={`block w-full rounded-lg px-7 py-2 text-left font-semibold break-keep hover:bg-[#f5f7fa] focus-visible:outline-2 focus-visible:outline-[#2186e9] ${easy ? 'min-h-14 text-[21px] leading-snug' : 'min-h-12 text-[17px]'}`}
                onClick={() =>
                  item === responseCenter
                    ? openResponseCenter()
                    : notify(`${item} 메뉴는 미리보기예요.`)
                }
              >
                {item}
              </button>
            </li>
          ))}
        </ul>
      </nav>
    </ScreenLayout>
  )
}
