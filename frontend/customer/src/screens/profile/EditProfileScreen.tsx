import { ScreenLayout } from '@/components/ScreenLayout'
import { button, field, Card, Heading } from '@/components/ui'
import { useNavigation } from '@/navigation'

type EditProfileScreenProps = {
  persist: (extra?: Record<string, unknown>) => boolean
  setToast: (message: string) => void
  phone: string
  setPhone: (phone: string) => void
}

export function EditProfileScreen({ persist, setToast, phone, setPhone }: EditProfileScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout
      title="내 정보 수정"
      footer={
        <button
          className={button}
          disabled={!/^01[016789]-?\d{3,4}-?\d{4}$/.test(phone)}
          onClick={() => {
            if (persist()) {
              setToast('이 브라우저에 연락처를 저장했어요.')
              go('profile')
            }
          }}
        >
          저장
        </button>
      }
    >
      <Heading
        title="휴대전화 번호 수정"
        description="연락처를 바꾸려면 새 번호를 입력해 주세요."
      />
      <Card title="현재 휴대전화 번호">{phone}</Card>
      <label className="mt-5 block text-sm font-bold">
        새 휴대전화 번호
        <input
          type="tel"
          aria-label="새 휴대전화 번호"
          className={field}
          value={phone}
          onChange={(e) => setPhone(e.target.value)}
        />
      </label>
      <p className="mt-3 text-sm text-[#345071]">이 브라우저의 데모 정보만 변경돼요.</p>
    </ScreenLayout>
  )
}
