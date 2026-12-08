import { ScreenLayout } from '@/components/ScreenLayout'
import { Icon } from '@/components/ui'
import { useNavigation } from '@/navigation'

const preventionServices = [
  {
    title: '금융거래 안심차단 서비스',
    description: '내 명의 금융거래를 보호하는 서비스',
    icon: 'shield',
    color: 'bg-[#e9edf9] text-[#4664a7]',
  },
  {
    title: '개인정보 노출자 사고예방 시스템',
    description: '개인정보 노출로 인한 금융거래 차단',
    icon: 'file',
    color: 'bg-[#fbe8eb] text-[#b73d51]',
  },
  {
    title: '명의도용 방지 서비스',
    description: '내 명의 휴대전화 개설 여부 확인 및 개통 방지',
    icon: 'user',
    color: 'bg-[#e5eefc] text-[#3567b1]',
  },
  {
    title: '계좌정보 통합관리 서비스',
    description: '내가 모르는 계좌, 대출 유무 확인',
    icon: 'wallet',
    color: 'bg-[#ddf2f4] text-[#23798c]',
  },
]

const responseActions = [
  {
    title: '보이스피싱',
    description: '피해 신고',
    icon: 'bell',
    color: 'bg-[#fce7e7] text-[#c34347]',
  },
  {
    title: '은행사칭',
    description: '불법번호 신고',
    icon: 'home',
    color: 'bg-[#eaf0f5] text-[#546c83]',
  },
  {
    title: '피해구제',
    description: '서류제출',
    icon: 'file',
    color: 'bg-[#e0edff] text-[#205cb1]',
    openApplication: true,
  },
  {
    title: '이의제기',
    description: '서류제출',
    icon: 'chat',
    color: 'bg-[#def3f5] text-[#23798c]',
  },
]

const focus = 'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#2186e9]'

export function ResponseCenterScreen({ easy, notify }: { easy: boolean; notify: (message: string) => void }) {
  const { go } = useNavigation()
  const headingSize = easy ? 'text-[22px]' : 'text-[18px]'

  return (
    <ScreenLayout title="보이스피싱 통합 대응센터" variant="menu" largeTitle={easy}>
      <section aria-labelledby="prevention-title" className="bg-[#edf2f6] px-4 py-6 sm:px-5">
        <h2 id="prevention-title" className={`mb-4 leading-snug font-bold break-keep ${headingSize}`}>
          피해가 의심된다면, 이렇게 대응하세요!
        </h2>
        <ul className="space-y-2.5">
          {preventionServices.map(({ title, description, icon, color }) => (
            <li key={title}>
              <button
                type="button"
                onClick={() => notify(`${title} 메뉴는 미리보기예요.`)}
                className={`flex min-h-[76px] w-full items-center gap-3 rounded-[17px] bg-white px-3.5 py-3 text-left hover:bg-[#f8fbff] ${focus}`}
              >
                <span className={`grid size-10 shrink-0 place-items-center rounded-xl ${color}`}>
                  <Icon name={icon} size={23} />
                </span>
                <span className="min-w-0 flex-1 break-keep">
                  <span className={`block leading-snug text-[#5e6973] ${easy ? 'text-[17px]' : 'text-[13px]'}`}>
                    {description}
                  </span>
                  <span className={`mt-1 block leading-snug font-bold ${easy ? 'text-[19px]' : 'text-[15px]'}`}>
                    {title}
                  </span>
                </span>
                <span className="text-[#60758b]">
                  <Icon name="arrow" size={15} />
                </span>
              </button>
            </li>
          ))}
        </ul>
      </section>

      <section aria-labelledby="response-title" className="px-4 pt-6 pb-9 sm:px-5">
        <h2 id="response-title" className={`mb-4 leading-snug font-bold break-keep ${headingSize}`}>
          앗 잠깐! 피해가 발생했나요?
        </h2>
        <ul className="grid grid-cols-2 gap-2.5">
          {responseActions.map(({ title, description, icon, color, openApplication }) => (
            <li key={title}>
              <button
                type="button"
                onClick={() =>
                  openApplication
                    ? go('reliefSubmission')
                    : notify(`${title} ${description} 메뉴는 미리보기예요.`)
                }
                className={`flex min-h-[122px] w-full flex-col rounded-[17px] border p-3.5 text-left hover:border-[#7eaae1] ${easy ? 'h-full min-w-0' : ''} ${openApplication ? 'border-[#b6d2f4] bg-[#f4f8fe]' : 'border-[#dae2ea] bg-white'} ${focus}`}
              >
                <span className={`leading-snug font-bold break-keep ${easy ? 'text-xl' : 'text-base'}`}>
                  {title}
                  <br />
                  {description}
                </span>
                <span className={`mt-3 grid size-9 place-items-center self-end rounded-xl ${color}`}>
                  <Icon name={icon} size={21} />
                </span>
              </button>
            </li>
          ))}
        </ul>
      </section>
    </ScreenLayout>
  )
}
