import { ScreenLayout } from '@/components/ScreenLayout'
import { button, secondary, Card, Timeline, Heading } from '@/components/ui'
import { useNavigation } from '@/navigation'

type ResultScreenProps = {
  caseId: string
}

export function ResultScreen({ caseId }: ResultScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout
      title="심사 결과"
      footer={
        <button className={button} onClick={() => go('submissionHistory')}>
          내 신청 내역
        </button>
      }
    >
      <Heading
        title="절차별 결과를 확인해 주세요"
        description={`${caseId} · 2026.11.22 결과 확정`}
      />
      <button className={`${secondary} mb-5 w-full`} onClick={() => go('submitted')}>
        제출 내용 보기
      </button>
      <h3 className="mb-3 font-bold">절차별 진행</h3>
      <div className="space-y-4">
        <Timeline title="환급" status="금감원 제출" />
        <button className={`${secondary} w-full`} onClick={() => go('refund')}>
          환급 결과 보기
        </button>
        <Timeline title="자율배상" status="배상 완료" />
        <button className={`${secondary} w-full`} onClick={() => go('compensation')}>
          자율배상 결과 보기
        </button>
        <Card title="확정 신청서 및 정정 이력" onClick={() => go('fixed')}>
          자율배상 확정본 보기
        </Card>
      </div>
    </ScreenLayout>
  )
}
