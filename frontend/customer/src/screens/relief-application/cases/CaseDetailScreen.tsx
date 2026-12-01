import { ScreenLayout } from '@/components/ScreenLayout'
import { button, secondary, Card, Notice, Timeline, Heading } from '@/components/ui'
import { useNavigation } from '@/navigation'

type CaseDetailScreenProps = {
  caseId: string
  supplemented: boolean
  additional: boolean
}

export function CaseDetailScreen({ caseId, supplemented, additional }: CaseDetailScreenProps) {
  const { go } = useNavigation()
  const onlyRefund = caseId.endsWith('116') && !additional
  return (
    <ScreenLayout
      title="사건 진행"
      footer={
        <button className={button} onClick={() => go(onlyRefund ? 'additional' : 'requests')}>
          {onlyRefund
            ? '자율배상 추가 신청'
            : supplemented
              ? '보완 제출 내역 보기'
              : '보완 요청 확인'}
        </button>
      }
    >
      <Heading title={caseId} description="2026.11.25 접수 · 피해 거래 2건 · 2,000,000원" />
      <button className={`${secondary} mb-4 w-full`} onClick={() => go('submitted')}>
        제출 내용 보기
      </button>
      {!onlyRefund && !caseId.includes('DEMO') && (
        <Notice
          title={supplemented ? '자율배상 심사가 다시 시작됐어요' : '자율배상만 보완이 필요해요'}
        >
          {supplemented
            ? '11.27에 제출한 보완 자료를 확인하고 있어요.'
            : '2026.12.04까지 필요한 서류를 제출해 주세요.'}
        </Notice>
      )}
      <h3 className="mb-3 mt-5 font-bold">절차별 진행</h3>
      <div className="space-y-3">
        <Timeline title="환급" status="심사 중" />
        {onlyRefund ? (
          <Card title="자율배상" onClick={() => go('additional')}>
            아직 신청하지 않았어요.
            <p className="mt-2 font-bold text-[#003bb5]">자율배상 추가 신청</p>
          </Card>
        ) : (
          <Timeline
            title="자율배상"
            status={
              additional && caseId.endsWith('116')
                ? '접수 완료'
                : supplemented
                  ? '심사 재개'
                  : '보완 대기'
            }
          />
        )}
        <Card title="확정 신청서">자율배상 신청서 확정 대기</Card>
      </div>
    </ScreenLayout>
  )
}
