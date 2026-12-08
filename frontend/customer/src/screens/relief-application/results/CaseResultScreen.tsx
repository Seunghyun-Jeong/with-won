import { won, type Procedure } from '@/application'
import {
  CaseFacts,
  HistoryButton,
  HistoryFacts,
  HistoryLayout,
  HistoryLink,
  HistoryNotice,
  historyCard,
  historyCopy,
} from '../cases/HistoryLayout'
import type { ReliefCase } from '../cases/caseHistory'

type Props = {
  item: ReliefCase
  procedure: Procedure
  onBack: () => void
  onMaterials: () => void
  onFinal: () => void
  onRetry?: () => void
}

export function CaseResultScreen({
  item,
  procedure,
  onBack,
  onMaterials,
  onFinal,
  onRetry,
}: Props) {
  const refund = procedure === 'refund'
  const stage = item[procedure]
  const paid = stage === 'paid'
  const declined = stage === 'declined'
  const returned = stage === 'returned'
  const decided = item.id === 'WO-2026-00103' ? '2026.11.22' : '2026.11.27'
  const value = refund ? 1_200_000 : 600_000
  const title = refund ? '환급금 내역' : '자율배상 결과'
  const heading = returned
    ? '자율배상 신청이 반려되었어요'
    : declined
      ? '자율배상 심사 결과가 나왔어요'
      : refund
        ? paid
          ? '피해환급금이 지급되었어요'
          : '피해환급금이 결정되었어요'
        : paid
          ? '자율배상금이 지급되었어요'
          : '자율배상이 승인되었어요'
  const resultLabel = returned ? '신청 반려' : declined ? '배상 불승인' : won(value)
  const payment = paid ? '모의 지급 완료' : '지급 확인 전'
  return (
    <HistoryLayout
      title={returned ? '신청 반려 결과' : title}
      heading={heading}
      description={
        refund
          ? '금융감독원의 결정 통지와 지급 내역을 확인해 주세요.'
          : '신청하신 절차의 심사 결과를 확인해 주세요.'
      }
      onBack={onBack}
      footer={<HistoryButton onClick={onBack}>신청 진행 현황 보기</HistoryButton>}
    >
      <section
        className="space-y-2 rounded-xl border border-[#d4e5f7] bg-[#eff6fd] p-4"
        aria-label="결과 요약"
      >
        <p className={historyCopy}>
          {declined || returned ? '심사 결과' : refund ? '확정 피해환급금' : '확정 배상금'}
        </p>
        <p className="text-[29px] leading-tight font-extrabold text-[#30363a]">{resultLabel}</p>
        <p className="text-sm font-bold text-[#0864ba]">
          {returned ? '제출 요건 확인 결과' : declined ? '지원 대상에 해당하지 않아요' : payment}
        </p>
      </section>
      {returned ? (
        <CaseFacts item={item} />
      ) : (
        <div className={historyCard}>
          <HistoryFacts
            rows={[
              ['접수번호', item.id],
              ['결정일', decided],
              ...(!refund ? [['심사 결과', declined ? '불승인' : '승인'] as const] : []),
              ...(!declined
                ? [
                    ['지급 상태', payment] as const,
                    ['입금 계좌', paid ? '우리은행 · 끝 2048' : '—'] as const,
                    ['지급일', paid ? decided : '—'] as const,
                  ]
                : []),
            ]}
          />
        </div>
      )}
      {refund ? (
        <HistoryNotice title="환급금 결정과 계좌 입금은 별도예요.">
          지급이 확인된 내역에 지급 완료가 표시돼요.
        </HistoryNotice>
      ) : (
        <HistoryNotice title="은행이 안내한 처리 사유" tone={returned ? 'warning' : 'info'}>
          {returned
            ? '필수 제출 자료가 확인되지 않아 신청이 반려되었어요.'
            : declined
              ? '제출된 거래 내역이 이 예시의 자율배상 지원 기준에 해당하지 않아요.'
              : '제출 서류와 거래 내용을 검토해 자율배상 대상으로 결정되었어요.'}
        </HistoryNotice>
      )}
      {onRetry && (
        <HistoryLink
          title="다시 신청하기"
          detail="제출 요건을 확인한 뒤 새로 신청할 수 있어요."
          action="신청"
          onClick={onRetry}
        />
      )}
      {!refund && !returned && (
        <HistoryLink
          title="확정 신청서"
          detail="은행이 확정한 신청서와 공개된 정정 이력"
          onClick={onFinal}
        />
      )}
      <HistoryLink title="제출한 신청서 및 서류" detail="신청서와 증빙 자료 확인" onClick={onMaterials} />
    </HistoryLayout>
  )
}
