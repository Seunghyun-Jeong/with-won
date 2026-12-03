import { ScreenLayout } from '@/components/ScreenLayout'
import { button } from '@/components/ui'
import { maskMobile, type CustomerContact } from '@/customerProfile'
import { useNavigation } from '@/navigation'

type ProfileScreenProps = {
  contact: CustomerContact
  name: string
  loginId: string
}

export function ProfileScreen({ contact, name, loginId }: ProfileScreenProps) {
  const { go } = useNavigation()
  const details = [
    ['이름', name],
    ['아이디', loginId],
    ['생년월일', contact.birthDate?.replace(/-/g, '.')],
    ['휴대폰번호', maskMobile(contact.phone)],
    ['이메일', contact.email],
    ['집주소', contact.address],
  ]

  return (
    <ScreenLayout
      title="내정보"
      variant="menu"
      hideScrollbar
      footer={<button type="button" className={button} onClick={() => go('editProfile')}>변경하기</button>}
    >
      <section aria-labelledby="profile-info" className="px-5 pt-9 pb-6 min-[390px]:px-6">
        <h2 id="profile-info" className="text-[22px] font-bold text-[#152b4d]">개인정보</h2>
        <dl className="mt-4 overflow-hidden rounded-[18px] border border-[#dce6f2] bg-[#f6f9fe]">
          {details.map(([label, value]) => (
            <div key={label} className="grid min-h-13 grid-cols-[5.25rem_minmax(0,1fr)] items-baseline gap-3 border-b border-[#e0e9f4] px-4 py-3.5 last:border-b-0">
              <dt className="text-sm text-[#52657c]">{label}</dt>
              <dd className={`text-right text-[15px] leading-relaxed whitespace-pre-line [overflow-wrap:anywhere] ${value ? 'font-semibold text-[#152b4d]' : 'text-[#596b80]'}`}>
                {value || '미등록'}
              </dd>
            </div>
          ))}
        </dl>
      </section>
    </ScreenLayout>
  )
}
