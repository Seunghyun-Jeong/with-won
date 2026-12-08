import { ScreenLayout } from '@/components/ScreenLayout'
import { button, Card, Notice, CheckCard, Heading } from '@/components/ui'
import { type Draft } from '@/application'
import { useNavigation } from '@/navigation'

type AdditionalApplicationReviewScreenProps = {
  draft: Draft
  update: (value: Partial<Draft>) => void
  persist: (extra?: Record<string, unknown>) => boolean
  setAdditional: (additional: boolean) => void
}

export function AdditionalApplicationReviewScreen({
  draft,
  update,
  persist,
  setAdditional,
}: AdditionalApplicationReviewScreenProps) {
  const { go, setModal } = useNavigation()
  return (
    <ScreenLayout
      title="추가 신청 확인"
      footer={
        <button
          className={button}
          disabled={!draft.confirmed}
          onClick={() => {
            if (persist({ additional: true })) {
              setAdditional(true)
              go('additionalComplete')
            }
          }}
        >
          자율배상 추가 제출
        </button>
      }
    >
      <Heading
        title="추가 신청 내용을 확인해 주세요"
        description="기존 환급 절차는 계속 진행돼요."
      />
      <div className="space-y-4">
        <Card title="기존 환급 신청" badge="신청함">
          기존 거래·증빙 · 읽기 전용
        </Card>
        <>
          <Card title="새로 제출할 신청서">자율배상 신청서 · 필수 항목 작성 완료</Card>
          <CheckCard
            title="신청 내용과 확약에 동의해요 · 필수"
            checked={draft.confirmed}
            onChange={() => update({ confirmed: !draft.confirmed })}
          >
            <button className="min-h-11 text-[#003bb5]" onClick={() => setModal('pledge')}>
              신청 확약 전문 보기
            </button>
          </CheckCard>
          <Notice>브라우저 미리보기입니다. 실제 은행에 접수되지 않아요.</Notice>
        </>
      </div>
    </ScreenLayout>
  )
}
