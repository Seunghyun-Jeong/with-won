import { ScreenLayout } from '@/components/ScreenLayout'
import { button } from '@/components/ui'
import { useNavigation } from '@/navigation'
import { ApplicationReceipt } from '../components/ApplicationReceipt'

type AdditionalApplicationCompleteScreenProps = {
  caseId: string
}

export function AdditionalApplicationCompleteScreen({
  caseId,
}: AdditionalApplicationCompleteScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout
      title="추가 신청 접수 완료"
      footer={
        <button className={button} onClick={() => go('detail')}>
          사건 진행 보기
        </button>
      }
    >
      <ApplicationReceipt title="자율배상 신청이 접수됐어요" caseId={caseId} />
    </ScreenLayout>
  )
}
