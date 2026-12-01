import { ScreenLayout } from '@/components/ScreenLayout'
import { button, Card, Notice, Heading } from '@/components/ui'
import { useNavigation } from '@/navigation'

type SupplementStatusScreenProps = {
  saved: string
  supplementText: string
  supplementFile: string
  showDocument: (name: string) => void
}

export function SupplementStatusScreen({
  saved,
  supplementText,
  supplementFile,
  showDocument,
}: SupplementStatusScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout
      title="보완 처리 현황"
      footer={
        <button className={button} onClick={() => go('detail')}>
          사건 진행 보기
        </button>
      }
    >
      <Heading
        title="보완 자료를 제출했어요"
        description="요청별 제출 상태와 보완 전후 내용을 확인할 수 있어요."
      />
      <div className="space-y-4">
        <Card title="신분증 사본 재등록" badge="제출 완료">
          자율배상 · 브라우저 데모 제출
        </Card>
        <Notice title="자율배상 심사 재개">
          다른 보완 요청이 남아 있으면 보완 대기가 유지돼요.
        </Notice>
        <Card title="제출 이력">기존 제출본 11.25 · 보완 제출본 {saved}</Card>
        <Card title="이전 제출본" onClick={() => showDocument('신분증_사본.png')}>
          최초 제출본
        </Card>
        <Card
          title="보완 제출본"
          onClick={() => showDocument(supplementFile || '신분증_사본_보완.png')}
        >
          {supplementText || '브라우저에 저장한 보완 자료'}
        </Card>
      </div>
    </ScreenLayout>
  )
}
