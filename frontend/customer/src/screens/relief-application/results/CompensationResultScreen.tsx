import { ScreenLayout } from '@/components/ScreenLayout'
import { button, Card, Notice, Heading } from '@/components/ui'
import { useNavigation } from '@/navigation'

type CompensationResultScreenProps = {
  caseId: string
}

export function CompensationResultScreen({ caseId }: CompensationResultScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout
      title="자율배상 결과"
      footer={
        <button className={button} onClick={() => go('result')}>
          결과 목록
        </button>
      }
    >
      <Heading title="자율배상이 완료됐어요" description={`${caseId} · 자율배상`} />
      <div className="space-y-4">
        <Notice title="확정 배상액" cyan>
          <p className="my-3 text-3xl font-bold text-[#142b4e]">600,000원</p>
          2026.11.22 14:35 모의 입금
        </Notice>
        <Card title="입금 계좌">우리은행 · 계좌 끝 2048</Card>
        <Card title="결과 사유">확정된 결과 사유를 불러온 뒤 표시돼요.</Card>
        <p className="text-xs text-[#345071]">
          PDF 원본의 예시 데이터이며 실제 처리 결과가 아닙니다.
        </p>
      </div>
    </ScreenLayout>
  )
}
