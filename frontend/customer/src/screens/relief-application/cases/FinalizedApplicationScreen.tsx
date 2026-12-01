import { ScreenLayout } from '@/components/ScreenLayout'
import { button, Card, Notice, Heading } from '@/components/ui'
import { type Draft } from '@/application'
import { useNavigation } from '@/navigation'

type FinalizedApplicationScreenProps = {
  draft: Draft
  caseId: string
}

export function FinalizedApplicationScreen({ draft, caseId }: FinalizedApplicationScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout
      title="확정 신청서"
      footer={
        <button className={button} onClick={() => go('result')}>
          심사 결과 보기
        </button>
      }
    >
      <Heading title="자율배상 신청서 확정본" description={`${caseId} · 2026.11.21 확정`} />
      <div className="space-y-4">
        <Notice title="신청서 확정">
          은행이 확정한 신청서입니다. 배상 또는 환급 결과는 심사 결과 화면에서 확인해 주세요.
        </Notice>
        <Card title="최초 사고 인지 일시">2026.11.18 14:30</Card>
        <Card title="사고 경위">
          {draft.story || '11월 18일 출금을 확인하고 피해 사실을 알게 됐어요.'}
        </Card>
        <Card title="정정 이력">11.21 · 최초 사고 인지 시각 14:40 → 14:30</Card>
        <Card title="문항별 답변">문항과 작성한 답변을 불러온 뒤 표시돼요.</Card>
      </div>
    </ScreenLayout>
  )
}
