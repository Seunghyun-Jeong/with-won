import { useRef, useState, type ReactNode } from 'react'
import { ScreenLayout } from '@/components/ScreenLayout'
import { Icon } from '@/components/ui'
import { useNavigation } from '@/navigation'

const documents = [
  { title: '신분증', details: ['주민등록증, 운전면허증, 외국인등록증'] },
  {
    title: '사건사고사실확인원',
    details: [
      '수사기관에 방문해 발급받을 수 있어요.',
      '발급 문의는 경찰 민원 상담 182로 연락해 주세요.',
    ],
  },
  {
    title: '본인서명사실확인서',
    details: [
      '은행에 제출할 확인서는 주민센터에서 최근 3개월 이내에 발급받은 서류를 준비해 주세요.',
      '정부24에서 발급하는 전자본인서명확인서는 행정기관 등 제출용이에요.',
    ],
  },
]

const questions = [
  {
    question: '전기통신금융사기가 무엇인가요?',
    answer: [
      '전화나 문자 등 전기통신을 이용해 사람을 속이거나 협박하여 본인 또는 제3자가 돈이나 재산상 이익을 얻는 행위를 말해요.',
      '상품이나 서비스 제공을 가장한 행위는 제외되지만, 대출 제공·알선·중개를 가장한 행위는 포함돼요.',
    ],
  },
  {
    question: '전기통신금융사기 제외대상은 무엇인가요?',
    answer: [
      '상품이나 서비스 제공을 가장한 사기는 피해금 환급 절차의 적용 대상에서 제외돼요. 적용 여부는 구체적인 피해 경위에 따라 달라질 수 있어요.',
      '제외 사례로는 대금 사기, 중고물품 사기, 인터넷 쇼핑몰 사기, 인터넷 게임 아이템 사기, 인터넷 취업 사기, 조건만남, 몸캠피싱 등이 있어요.',
    ],
  },
  {
    question: '채권소멸 절차가 무엇인가요?',
    answer: [
      '사기이용계좌에 남은 돈을 피해자에게 돌려주기 위해 해당 금액에 대한 계좌 명의인의 권리를 소멸시키는 절차예요.',
      '최초 개시 공고일부터 2개월이 지나면 대상 채권이 소멸돼요. 진행 중 명의인이 이의를 제기하거나 법적 절차가 진행되면 결과에 따라 절차가 종료될 수 있어요.',
    ],
  },
  {
    question: '피해 환급금은 언제 돌려받을 수 있나요?',
    answer: [
      '채권소멸일부터 14일 이내에 금융감독원이 환급 대상과 금액을 결정해 피해자와 금융회사에 알려요. 통지를 받은 금융회사가 환급금을 지급해요.',
      '환급은 사기이용계좌에 남아 있는 금액을 한도로 이루어져요. 피해자가 여러 명인 경우 금융감독원의 결정에 따라 나눠 받아요.',
    ],
  },
]

function SubmissionStep({
  title,
  icon,
  color,
  children,
}: {
  title: string
  icon: string
  color: string
  children: ReactNode
}) {
  return (
    <li className="group grid grid-cols-[40px_minmax(0,1fr)] gap-3 pb-6 last:pb-0">
      <div className="flex flex-col items-center gap-2">
        <span className={`grid size-10 place-items-center rounded-xl ${color}`}>
          <Icon name={icon} size={22} />
        </span>
        <span
          aria-hidden="true"
          className="min-h-2 flex-1 border-l-2 border-dotted border-[#adb7c2] group-last:hidden"
        />
      </div>
      <div>
        <h3 className="text-base leading-snug font-bold">{title}</h3>
        <div className="mt-2 text-sm leading-relaxed break-keep text-[#586572]">{children}</div>
      </div>
    </li>
  )
}

const focus = 'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0]'

export function ReliefApplicationStartScreen({
  start,
  resume,
}: {
  start: () => void
  resume?: () => void
}) {
  const { go } = useNavigation()
  const heading = useRef<HTMLHeadingElement>(null)
  const content = useRef<HTMLElement>(null)
  const [showTop, setShowTop] = useState(false)

  return (
    <ScreenLayout
      variant="submission"
      mainRef={content}
      onMainScroll={(event) => setShowTop(event.currentTarget.scrollTop > 240)}
      footer={
        <div className="relative flex flex-col gap-1">
          {showTop && (
            <button
              type="button"
              aria-label="맨 위로 이동"
              className={`absolute right-0 bottom-[calc(100%+22px)] grid size-11 place-items-center rounded-full border border-[#e1e9f0] bg-white text-[#37516b] shadow-md ${focus}`}
              onClick={() => {
                heading.current?.focus({ preventScroll: true })
                const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
                content.current?.scrollTo({ top: 0, behavior: reduceMotion ? 'instant' : 'smooth' })
              }}
            >
              <Icon name="up" size={22} />
            </button>
          )}
          <button
            type="button"
            onClick={start}
            className={`min-h-13 rounded-[13px] bg-[#1474ce] px-5 py-3 text-base font-bold text-white hover:bg-[#1066b8] ${focus}`}
          >
            진행하기
          </button>
          {resume && (
            <button
              type="button"
              onClick={resume}
              className={`min-h-11 rounded-lg px-3 text-sm font-semibold text-[#126ac0] hover:bg-[#f4f8fe] ${focus}`}
            >
              임시 저장한 신청 이어서 작성
            </button>
          )}
          <button
            type="button"
            onClick={() => go('submissionHistory')}
            className={`mx-auto min-h-11 rounded-lg px-3 text-sm font-semibold text-[#586572] underline underline-offset-4 ${focus}`}
          >
            신청내역 조회하기
          </button>
        </div>
      }
    >
      <p className="text-sm font-semibold text-[#326486]">비대면 피해구제 서류제출</p>
      <h1
        ref={heading}
        tabIndex={-1}
        className="mt-2 text-[25px] leading-snug font-extrabold break-keep outline-none"
      >
        피해구제 신청을 진행할게요
      </h1>

      <section aria-labelledby="submission-steps" className="mt-7">
        <h2 id="submission-steps" className="mb-4 text-lg font-bold">
          진행순서
        </h2>
        <ol>
          <SubmissionStep title="서류제출 (미리 준비해주세요)" icon="file" color="bg-[#e5f5f7] text-[#247e8e]">
            <ul className="list-disc space-y-2 pl-4">
              {documents.map(({ title, details }) => (
                <li key={title}>
                  <span className="font-semibold text-[#394958]">{title}</span>
                  {details.map((detail) => (
                    <p key={detail}>{detail}</p>
                  ))}
                </li>
              ))}
            </ul>
          </SubmissionStep>
          <SubmissionStep title="서류 검토" icon="editFile" color="bg-[#e7f0ff] text-[#2364ad]">
            <ul className="list-disc space-y-1 pl-4">
              <li>접수 후 추가 서류 제출 등 보완이 필요할 수 있어요.</li>
              <li>전기통신금융사기 제외대상이거나 서류가 미비하면 접수가 반려될 수 있어요.</li>
            </ul>
          </SubmissionStep>
          <SubmissionStep title="신청 완료" icon="mail" color="bg-[#f1edff] text-[#6c51ad]">
            <p>접수가 완료되면 피해금이 입금된 은행에서 지급정지사실 통지서를 우편으로 보내 드려요.</p>
          </SubmissionStep>
        </ol>
      </section>

      <section aria-labelledby="submission-faq" className="mt-7 border-t border-[#e6edf3] pt-6">
        <h2 id="submission-faq" className="mb-4 text-lg font-bold">
          자주 묻는 질문
        </h2>
        <dl className="space-y-5">
          {questions.map(({ question, answer }) => (
            <div key={question}>
              <dt className="flex items-baseline gap-2 text-base leading-snug font-bold break-keep">
                <span aria-hidden="true" className="text-[#1474ce]">
                  Q
                </span>
                {question}
              </dt>
              <dd className="mt-2 space-y-2 rounded-xl bg-[#f2f6fa] p-4 text-sm leading-relaxed break-keep text-[#52616e]">
                {answer.map((paragraph) => (
                  <p key={paragraph}>{paragraph}</p>
                ))}
              </dd>
            </div>
          ))}
        </dl>
      </section>
    </ScreenLayout>
  )
}
