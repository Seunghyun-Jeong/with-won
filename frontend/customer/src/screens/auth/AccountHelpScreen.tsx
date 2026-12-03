import { ScreenLayout } from '@/components/ScreenLayout'
import { button, Icon } from '@/components/ui'
import { useNavigation } from '@/navigation'

const accountHelp = {
  signup: {
    title: '회원가입',
    heading: 'WithWon 계정 만들기',
    description: 'WithWon 계정이 필요하다면 서비스 운영 담당자에게 계정 발급 방법을 문의해 주세요.',
    icon: 'user',
  },
  findId: {
    title: 'ID 찾기',
    heading: '아이디가 기억나지 않나요?',
    description: '계정을 발급한 서비스 운영 담당자에게 본인 확인 및 아이디 조회 방법을 문의해 주세요.',
    icon: 'user',
  },
  resetPassword: {
    title: '비밀번호 찾기',
    heading: '비밀번호를 다시 설정하려면',
    description: '계정을 발급한 서비스 운영 담당자에게 비밀번호 재설정을 요청해 주세요. 기존 비밀번호는 알려주지 않아도 돼요.',
    icon: 'shield',
  },
}

export function AccountHelpScreen({ screen }: { screen: keyof typeof accountHelp }) {
  const { back } = useNavigation()
  const { title, heading, description, icon } = accountHelp[screen]

  return (
    <ScreenLayout title={title} footer={<button type="button" className={button} onClick={back}>로그인으로 돌아가기</button>} hideScrollbar>
      <section className="mt-3 rounded-[24px] border border-[#dce8f6] bg-white p-6">
        <span className="grid size-11 place-items-center rounded-xl bg-[#e8f2ff] text-[#245b91]"><Icon name={icon} /></span>
        <h2 className="mt-4 text-xl leading-snug font-bold break-keep">{heading}</h2>
        <p className="mt-3 text-base leading-relaxed break-keep text-[#435970]">{description}</p>
      </section>
    </ScreenLayout>
  )
}
