import { ScreenLayout } from '@/components/ScreenLayout'
import { button, Card, Notice, Heading } from '@/components/ui'
import { useNavigation } from '@/navigation'

type RefundResultScreenProps = {
  caseId: string
}

export function RefundResultScreen({ caseId }: RefundResultScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout
      title="환급 결과"
      footer={
        <button className={button} onClick={() => go('result')}>
          결과 목록
        </button>
      }
    >
      <Heading title="금융감독원에 제출했어요" description={`${caseId} · 환급`} />
      <div className="space-y-4">
        <Card title="금감원 제출" badge="자료 제출 완료">
          2026.11.22 제출
        </Card>
        <Notice>
          이 화면은 자료 제출 단계를 안내해요.
          <br />
          환급금 지급 여부와 금액은 이후 절차에서 결정돼요.
        </Notice>
        <Card title="결과 사유">확정된 결과 사유를 불러온 뒤 표시돼요.</Card>
        <p className="text-xs text-[#345071]">
          PDF 원본의 예시 데이터이며 실제 처리 결과가 아닙니다.
        </p>
      </div>
    </ScreenLayout>
  )
}
