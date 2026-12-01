import { ScreenLayout } from '@/components/ScreenLayout'
import { button, Card, Heading } from '@/components/ui'
import { useNavigation } from '@/navigation'

type SupplementRequestsScreenProps = {
  caseId: string
  supplemented: boolean
}

export function SupplementRequestsScreen({ caseId, supplemented }: SupplementRequestsScreenProps) {
  const { go, setModal } = useNavigation()
  return (
    <ScreenLayout
      title="보완 요청"
      footer={
        <button className={button} onClick={() => go('detail')}>
          사건 진행으로
        </button>
      }
    >
      <Heading
        title="보완 요청과 제출 이력"
        description={`${caseId} · 요청별 사유와 제출 상태를 확인해요.`}
      />
      <h3 className="mb-3 font-bold">최근 보완 요청</h3>
      <Card
        title="신분증 사본 재등록"
        badge={supplemented ? '제출 완료' : '보완 대기'}
        onClick={() => go(supplemented ? 'supplemented' : 'supplement')}
      >
        자율배상 · {supplemented ? '2026.11.27 재제출' : '2026.12.04까지 제출'}
      </Card>
      <h3 className="mb-3 mt-5 font-bold">이전 요청</h3>
      <Card title="이체 내역 확인 자료" badge="처리 완료" onClick={() => setModal('previous')}>
        환급 · 2026.11.26 제출
      </Card>
    </ScreenLayout>
  )
}
