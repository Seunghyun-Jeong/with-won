import { won } from '@/application'
import type { EvidenceApplication, EvidenceTransfer } from '@/customerApi'
import { awarenessDateLabel, awarenessTimeLabel } from './applicationDates'
import { mutedText, secondaryButton } from './DocumentAttachments'
import { evidenceNarrative, evidenceOccurrenceDate, evidenceRefundAccount } from './evidenceApplication'

const sectionTitle = 'text-[17px] leading-[1.55] font-semibold break-keep'
const reviewValue = 'mt-2 min-h-11 rounded-[10px] border border-[#cdd9e4] bg-[#f4f7fa] px-3 py-2.5 text-base whitespace-pre-wrap text-[#23374c] [overflow-wrap:anywhere]'

export function EvidenceIncidentReview({ source, refund, requestsRefund, compensationTransfers, disabled, onChooseRefund, onEditFiles }: {
  source: EvidenceApplication
  refund: ReturnType<typeof evidenceRefundAccount>
  requestsRefund: boolean
  compensationTransfers: EvidenceTransfer[]
  disabled: boolean
  onChooseRefund: () => void
  onEditFiles: () => void
}) {
  const narrative = evidenceNarrative(source)
  const dates = [
    ['사고 발생일', evidenceOccurrenceDate(source)],
    [awarenessDateLabel, source.recognizedAt.slice(0, 10)],
  ]
  const reportItems = [
    { label: '수사기관', value: source.police?.agency },
    { label: '수사기관 신고일', value: source.police?.reportDate },
    { label: '경찰 사건번호', value: source.police?.reportNumber },
    { label: awarenessTimeLabel, value: source.recognizedAt.slice(11, 16) },
  ].filter(({ value }) => value)

  return (
    <div className="space-y-5">
      {source.relief && (
        <>
          <dl className="space-y-5">
            {dates.map(([label, value]) => (
              <div key={label}>
                <dt className={sectionTitle}>{label}</dt>
                <dd className={reviewValue}>{value || '서류에서 확인되지 않음'}</dd>
              </div>
            ))}
          </dl>
          <section aria-labelledby="evidence-narrative-heading">
            <h3 id="evidence-narrative-heading" className={sectionTitle}>피해 경위</h3>
            <p className={reviewValue}>{narrative || '서류에서 확인되지 않음'}</p>
          </section>
          {compensationTransfers.length > 0 && (
            <section aria-labelledby="evidence-compensation-transfers" className="space-y-2 rounded-xl bg-[#f4f5f7] p-4">
              <h3 id="evidence-compensation-transfers" className={sectionTitle}>책임분담 대상 거래</h3>
              <ul className={`space-y-1 ${mutedText}`}>
                {compensationTransfers.map(({ at, bank, account, amount }, index) => (
                  <li key={index}>{[at.replace('T', ' '), bank, account, won(amount)].filter(Boolean).join(' · ')}</li>
                ))}
              </ul>
            </section>
          )}
          {reportItems.length > 0 && (
            <details className="space-y-3 rounded-xl bg-[#f4f5f7] p-4">
              <summary className="cursor-pointer text-sm font-bold text-[#203b57]">신고 및 거래 확인 정보</summary>
              <dl className="divide-y divide-[#dfe8ef] text-sm">
                {reportItems.map(({ label, value }) => (
                  <div key={label} className="flex justify-between gap-3 py-2">
                    <dt className="shrink-0 text-[#4f5c68]">{label}</dt>
                    <dd className="min-w-0 text-right font-semibold [overflow-wrap:anywhere]">{value}</dd>
                  </div>
                ))}
              </dl>
            </details>
          )}
          {requestsRefund && (
            <section aria-labelledby="evidence-refund-heading" className="space-y-2 rounded-xl bg-[#f4f5f7] p-4">
              <h3 id="evidence-refund-heading" className={sectionTitle}>환급 계좌</h3>
              {refund ? (
                <p className={mutedText}>{refund.financialInstitution} {refund.accountInfo} {refund.holderName}</p>
              ) : (
                <>
                  <p className={mutedText}>서류의 환급 계좌가 비어 있어요.</p>
                  <button className={secondaryButton} type="button" disabled={disabled} onClick={onChooseRefund}>
                    선택한 출금계좌로 환급받기
                  </button>
                </>
              )}
            </section>
          )}
        </>
      )}
      <button type="button" className={secondaryButton} disabled={disabled} onClick={onEditFiles}>첨부 서류 수정</button>
    </div>
  )
}
