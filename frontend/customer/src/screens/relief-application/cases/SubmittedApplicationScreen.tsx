import { ScreenLayout } from '@/components/ScreenLayout'
import { button, Card, Notice, Heading } from '@/components/ui'
import { useNavigation } from '@/navigation'

type SubmittedApplicationScreenProps = {
  caseId: string
  showDocument: (name: string) => void
}

export function SubmittedApplicationScreen({
  caseId,
  showDocument,
}: SubmittedApplicationScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout
      title="제출한 신청 내용"
      footer={
        <button className={button} onClick={() => go(caseId.endsWith('103') ? 'result' : 'detail')}>
          사건 진행 보기
        </button>
      }
    >
      <Heading
        title="제출한 신청 내용"
        description="접수 당시 제출한 내용과 증빙을 확인할 수 있어요."
      />
      <Notice title="사건번호" cyan>
        <p className="text-xl font-bold">{caseId}</p>2026.11.25 14:26
      </Notice>
      <h3 className="mb-3 mt-5 font-bold">신청 내용</h3>
      <Card title="피해 거래 · 일시 및 금액">
        2건 · 합계 2,000,000원<p className="mt-2">접수 당시 제출한 거래 · 읽기 전용</p>
      </Card>
      <h3 className="mb-3 mt-5 font-bold">제출 증빙</h3>
      <div className="space-y-3">
        {['피해구제신청서.pdf', '사건사고사실확인원.pdf', '신분증_사본.png'].map((n) => (
          <Card title={n} key={n} onClick={() => showDocument(n)}>
            원본 미리보기 예시
          </Card>
        ))}
        <Card title="제출한 자율배상 신청서" onClick={() => go('form')}>
          제출본 자세히 보기
        </Card>
      </div>
    </ScreenLayout>
  )
}
