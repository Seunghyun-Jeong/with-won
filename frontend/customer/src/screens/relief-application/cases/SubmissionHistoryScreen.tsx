import { memo, useId, useState } from 'react'
import { applicationProcedureLabel, applicationProcedures, displayReceiptNumber } from '@/application'
import { ScreenLayout } from '@/components/ScreenLayout'
import { Icon, button } from '@/components/ui'
import {
  featuredExamples,
  otherExamples,
  caseDate,
  caseStatus,
  type CaseActivity,
  type ReliefCase,
} from './caseHistory'
import { customerProcedureNames, procedureStatusLabel } from './customerCaseHistory'
import {
  HistoryButton,
  HistoryLayout,
  HistoryLink,
  historySubheading,
} from './HistoryLayout'

type HistoryProps = {
  records: ReliefCase[]
  activities: Record<string, CaseActivity>
  onOpen: (item: ReliefCase) => void
  onBack: () => void
  server?: { loading: boolean; error?: string; retry: () => void }
}

export const SubmissionHistoryScreen = memo(function SubmissionHistoryScreen({
  records,
  activities,
  onOpen,
  onBack,
  server,
}: HistoryProps) {
  const dateId = useId()
  const [selectedDate, setSelectedDate] = useState('')
  const dates = [...new Set(records.flatMap(({ submittedAt }) => submittedAt ? [caseDate(submittedAt)] : []))]
    .sort()
    .reverse()
  const visibleRecords = selectedDate && selectedDate !== 'all'
    ? records.filter(({ submittedAt }) => caseDate(submittedAt) === selectedDate)
    : records

  return (
    <ScreenLayout
      variant="menu"
      title="비대면 피해구제 서류제출 내역"
      onBack={onBack}
      footer={<button type="button" className={button} onClick={onBack}>확인</button>}
    >
      <div className="space-y-7 px-5 pt-7 pb-9 min-[390px]:px-6">
        <section aria-labelledby="history-count" className="space-y-3 rounded-2xl border border-[#d9e6f7] bg-[#edf4ff] px-4 py-5">
          <h2
            id="history-count"
            aria-live="polite"
            className="text-[22px] leading-snug font-extrabold break-keep tracking-[-0.03em] text-[#152b4d]"
          >
            총 <span className="text-[#0636a5]">{visibleRecords.length}건</span>의 신청 내역이 있어요
          </h2>
          <p className="border-t border-[#d9e6f7] pt-3 text-sm leading-relaxed break-keep text-[#45607d]">
            {server ? '접수된 신청 내역 중' : '이 브라우저에 저장한 신청 내역 중'}
            <br />
            최근 6개월 이내 신청건만 조회할 수 있어요.
          </p>
        </section>
        <section className="space-y-2.5">
          <label htmlFor={dateId} className={`block ${historySubheading}`}>신청일</label>
          <div className="relative">
            <select
              id={dateId}
              value={selectedDate}
              onChange={(event) => setSelectedDate(event.target.value)}
              className={`min-h-13 w-full appearance-none rounded-xl border border-[#c5d7ec] bg-white px-4 py-3 pr-12 text-base focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#0636a5] ${selectedDate ? 'font-bold text-[#152b4d]' : 'text-[#586572]'}`}
            >
              <option value="" disabled>선택</option>
              {dates.length ? (
                <>
                  <option value="all">전체 신청일</option>
                  {dates.map((date) => <option key={date} value={date}>{date}</option>)}
                </>
              ) : (
                <option disabled>선택할 수 있는 신청일이 없어요</option>
              )}
            </select>
            <span aria-hidden="true" className="pointer-events-none absolute top-1/2 right-4 -translate-y-1/2 rotate-90 text-[#345071]">
              <Icon name="arrow" size={17} />
            </span>
          </div>
        </section>
        <section aria-labelledby="my-cases" className="space-y-3 border-t border-[#e3ebf4] pt-5">
          <h3 id="my-cases" className={historySubheading}>신청내역</h3>
          {server?.loading && <p role="status" className="text-sm text-[#545d65]">신청 내역을 불러오고 있어요.</p>}
          {server?.error && (
            <div role="alert" className="space-y-2 text-sm">
              <p>{server.error}</p>
              <button type="button" className="min-h-11 font-bold text-[#0864ba] underline" onClick={server.retry}>다시 조회</button>
            </div>
          )}
          {server && !server.loading && !server.error && visibleRecords.length === 0 && (
            <p className="text-sm text-[#545d65]">조회할 신청 내역이 없어요.</p>
          )}
          {visibleRecords.length > 0 && (
            <ul className="space-y-2.5">
              {visibleRecords.map((item) => (
                <li key={item.id}>
                  <HistoryLink
                    title={displayReceiptNumber(item.id)}
                    detail={<>
                      <span className="block">{caseDate(item.submittedAt)} · {caseStatus(item, activities[item.id])}</span>
                      {applicationProcedures.map((procedure) => {
                        const status = item.procedureStatuses?.[procedure]
                        return status && <span key={procedure} className="block">
                          {customerProcedureNames[procedure]} · {procedureStatusLabel(status)}
                        </span>
                      })}
                    </>}
                    action="상세"
                    onClick={() => onOpen(item)}
                  />
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </ScreenLayout>
  )
})

export const SubmissionExamplesScreen = memo(function SubmissionExamplesScreen({
  activities,
  onOpen,
  onBack,
}: Omit<HistoryProps, 'records'>) {
  const renderRow = (item: ReliefCase) => (
    <li key={item.id}>
      <HistoryLink
        title={item.id}
        detail={`${caseDate(item.submittedAt)} · ${applicationProcedureLabel} · ${caseStatus(item, activities[item.id])}`}
        action="상세"
        onClick={() => onOpen(item)}
      />
    </li>
  )

  return (
    <HistoryLayout
      title="피해구제 진행 절차 예시"
      heading="진행 절차 예시"
      description="보완 요청부터 환급·배상 결과까지 예시로 확인할 수 있어요."
      onBack={onBack}
      footer={<HistoryButton onClick={onBack}>확인</HistoryButton>}
    >
      <section aria-label="진행 상태 예시 목록" className="space-y-3">
        <ul className="space-y-2.5">{featuredExamples.map(renderRow)}</ul>
        <details className="group rounded-xl border border-[#dce6ef]">
          <summary className="flex min-h-12 cursor-pointer list-none items-center justify-between gap-2 px-4 py-3 text-sm font-bold text-[#0864ba] focus-visible:outline-2 [&::-webkit-details-marker]:hidden">
            다른 진행 상태 보기
            <span className="rotate-90 group-open:-rotate-90" aria-hidden="true">
              <Icon name="arrow" size={16} />
            </span>
          </summary>
          <ul className="space-y-2.5 px-3 pb-3">{otherExamples.map(renderRow)}</ul>
        </details>
      </section>
    </HistoryLayout>
  )
})
