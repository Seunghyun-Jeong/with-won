import { ScreenLayout } from '@/components/ScreenLayout'
import { Card, Notice, Heading } from '@/components/ui'
import { useNavigation } from '@/navigation'

type ProfileScreenProps = {
  phone: string
}

export function ProfileScreen({ phone }: ProfileScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout title="내 정보">
      <Heading title="고객님" description="아이디  WithWon_•••" />
      <Notice>로그인 없이 이용하는 미리보기 계정이에요.</Notice>
      <h3 className="mb-3 mt-5 font-bold">연락처</h3>
      <Card title="휴대전화 번호" onClick={() => go('editProfile')}>
        {phone}
        <p className="mt-2 font-bold text-[#003bb5]">정보 수정</p>
      </Card>
    </ScreenLayout>
  )
}
