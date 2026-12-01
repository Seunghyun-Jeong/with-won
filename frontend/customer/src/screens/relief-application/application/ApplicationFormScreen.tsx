import { ScreenLayout } from '@/components/ScreenLayout'
import { button, Card, Heading } from '@/components/ui'
import { type Draft } from '@/application'
import { useNavigation } from '@/navigation'

type ApplicationFormScreenProps = {
  draft: Draft
  update: (value: Partial<Draft>) => void
}

export function ApplicationFormScreen({ draft, update }: ApplicationFormScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout
      title="제출한 신청서"
      footer={
        <button
          className={button}
          onClick={() => {
            update({ step: draft.debitAccount && draft.transactions.length ? 6 : 2 })
            go('apply')
          }}
        >
          신청서 수정
        </button>
      }
    >
      <Heading title="작성한 신청서" description="제출 전에 작성한 내용을 확인할 수 있어요." />
      <div className="space-y-4">
        <Card title="최초 사고 인지 일시">{draft.incident.replace('T', ' ')}</Card>
        <Card title="사고 경위">
          {draft.story || '11월 18일 출금을 확인하고 피해 사실을 알게 됐어요.'}
        </Card>
        <Card title="기타 참고사항">
          {draft.notes || '입력한 기타 참고사항이 있으면 여기에 표시돼요.'}
        </Card>
        <Card title="문항별 답변">문항과 작성한 답변을 불러온 뒤 표시돼요.</Card>
      </div>
    </ScreenLayout>
  )
}
