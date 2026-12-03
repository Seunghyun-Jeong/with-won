import { ScreenLayout } from '@/components/ScreenLayout'
import { Card, Heading, secondary } from '@/components/ui'
import { useNavigation } from '@/navigation'

type ProfileScreenProps = {
  phone: string
  name: string
  loginId: string
  onLogout: () => void
}

export function ProfileScreen({ phone, name, loginId, onLogout }: ProfileScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout title="내 정보" footer={<button type="button" className={`${secondary} w-full`} onClick={onLogout}>로그아웃</button>}>
      <Heading title={`${name}님`} description={`아이디  ${loginId}`} />
      <h3 className="mb-3 mt-5 font-bold">미리보기 연락처</h3>
      <Card title="휴대전화 번호" onClick={() => go('editProfile')}>
        {phone}
        <p className="mt-2 font-bold text-[#003bb5]">정보 수정</p>
      </Card>
    </ScreenLayout>
  )
}
