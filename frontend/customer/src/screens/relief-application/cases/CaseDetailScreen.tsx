import { applicationProcedures, procedureNames, type Procedure } from '@/application'
import type { ReactNode } from 'react'
import { ScreenLayout } from '@/components/ScreenLayout'
import { ApplicationPdfActions } from '../application/ApplicationPdfActions'
import { applicationButton } from '../application/ApplicationStepLayout'
import {
  canSubmitSupplement,
  caseDate,
  caseStatus,
  hasSubmittedProcedure,
  requestDeadline,
  savedSupplement,
  type CaseActivity,
  type CompensationStage,
  type RefundStage,
  type ReliefCase,
} from './caseHistory'
import { CaseFacts, HistoryNotice } from './HistoryLayout'
import { customerProcedureNames, customerProcedureSteps, customerStepPosition, procedureStatusLabel } from './customerCaseHistory'

type TrackPoint = { index: number; label: string; detail: string; attention?: boolean; endedEarly?: boolean; waiting?: boolean }
const refundSteps = [
  ['금감원', '제출'],
  ['환급 절차', '진행'],
  ['환급금', '확정'],
  ['환급', '완료'],
]
const compensationSteps = [
  ['피해 내역', '확인'],
  ['배상', '심사'],
  ['배상금', '산정'],
  ['결과', '확정'],
  ['처리', '완료'],
]
const customerStepLabel = (status: string) => status === 'REVIEW' ? ['심사'] : procedureStatusLabel(status).split(' ')
const customerStepLabels = {
  refund: customerProcedureSteps.refund.map(customerStepLabel),
  compensation: customerProcedureSteps.compensation.map(customerStepLabel),
}

const customerStateDetails: Record<string, string> = {
  REVIEW: '제출한 서류와 피해 거래를 심사하고 있어요.',
  AWAITING_SUPPLEMENT: '요청한 서류를 확인한 뒤 심사를 이어갈게요.',
  FSS_SUBMITTED: '금융감독원에 피해구제 자료를 제출했어요.',
  REFUND_CONFIRMED: '환급금이 확정됐어요. 지급이 확인되면 환급 완료로 표시돼요.',
  BRANCH_PAID: '영업점에서 환급금을 지급했어요. 담당자가 지급 내역을 확인하면 환급 완료로 표시돼요.',
  REFUNDED: '환급금 지급이 확인되어 환급 절차가 종료됐어요.',
  APPROVED: '자율배상이 승인됐어요.',
  PAYOUT_PENDING: '배상금 입금을 기다리고 있어요.',
  COMPLETED: '배상금 입금이 확인되어 자율배상 절차가 종료됐어요.',
  REJECTED: '신청이 반려되어 이 절차가 종료됐어요.',
  WITHDRAWN: '신청이 철회되어 이 절차가 종료됐어요.',
}

function customerTrackPoint(procedure: Procedure, status: string): TrackPoint {
  if (status === 'RECEIVED') return awaitingAssignment
  const endedEarly = status === 'REJECTED' || status === 'WITHDRAWN'
  return {
    index: customerProcedureSteps[procedure].indexOf(customerStepPosition(status)),
    label: procedureStatusLabel(status),
    detail: customerStateDetails[status] ?? '현재 신청 상태를 확인하고 있어요.',
    attention: status === 'AWAITING_SUPPLEMENT' || endedEarly,
    endedEarly,
  }
}

const beforeReview: TrackPoint = { index: -1, label: '진행 전', detail: '서류 확인 후 진행돼요.' }
// 접수는 됐지만 아직 담당자가 사건을 맡기 전(사건 RECEIVED). 담당자가 "담당"을 누르면 IN_REVIEW 가 되고
// 목록 화면이 10초마다 확인해 첫 단계(심사)에 위비가 나타난다. 그 전까지 기다리는 중임이 한눈에 보이게 한다.
const awaitingAssignment: TrackPoint = {
  index: -1,
  label: '담당자 배정 대기',
  detail: '담당자가 사건을 맡으면 심사가 시작되고, 이 화면에도 바로 표시돼요.',
  waiting: true,
}
const notSubmitted: TrackPoint = { index: -1, label: '미신청', detail: '제출한 서류가 없어요.' }

const refundPoints: Record<RefundStage, TrackPoint> = {
  review: beforeReview,
  submitted: { index: 0, label: '금감원 제출', detail: '금융감독원에 피해구제 자료를 제출했어요.' },
  processing: { index: 1, label: '진행 중', detail: '피해금을 돌려받기 위한 절차가 진행 중이에요.' },
  appeal: {
    index: 1,
    label: '진행 중',
    detail: '사기이용계좌의 채권소멸 절차를 진행하고 있어요. 심사 상황에 따라 기간이 달라질 수 있어요.',
  },
  decided: {
    index: 2,
    label: '환급금 확정',
    detail: '결정된 환급금을 확인할 수 있어요. 계좌 입금 여부는 별도로 확인해 주세요.',
  },
  paid: { index: 3, label: '환급 완료', detail: '피해환급금 지급이 완료되었어요.' },
  ended: { index: 1, label: '신청 종료', detail: '이 신청의 환급 절차가 종료되었어요.', attention: true },
}

const compensationPoints: Record<CompensationStage, TrackPoint> = {
  review: beforeReview,
  verified: {
    index: 0,
    label: '서류 확인 완료',
    detail: '제출한 서류를 확인했어요. 배상 심사를 준비하고 있어요.',
  },
  examining: {
    index: 1,
    label: '심사 중',
    detail: '피해 경위와 제출 자료를 토대로 배상 대상인지 확인하고 있어요.',
  },
  waiting: {
    index: 1,
    label: '환급 결과 대기',
    detail: '피해금 환급 결과가 확인되면 배상 심사를 이어가요.',
  },
  calculating: { index: 2, label: '산정 중', detail: '심사 내용을 토대로 배상금을 산정하고 있어요.' },
  approved: {
    index: 3,
    label: '결과 확정',
    detail: '배상이 승인되었어요. 입금 여부는 결과 화면에서 확인해 주세요.',
  },
  paid: { index: 4, label: '지급 완료', detail: '배상금 지급이 완료되었어요.' },
  declined: {
    index: 4,
    label: '불승인',
    detail: '배상 심사가 종료되었어요. 결과와 안내 사유를 확인해 주세요.',
  },
  returned: {
    index: 0,
    label: '신청 반려',
    detail: '신청 요건을 확인한 결과 반려되었어요.',
    attention: true,
  },
  ended: {
    index: 1,
    label: '신청 종료',
    detail: '보완 서류 제출 기한이 지나 자율배상 신청이 종료되었어요.',
    attention: true,
  },
}

const statusHeadings: Record<string, [string, string]> = {
  '심사 중': ['신청을 심사하고 있어요', '제출한 서류와 피해 거래를 확인하고 있어요.'],
  '보완 대기': ['추가 서류를 기다리고 있어요', '요청한 서류를 제출하면 심사를 이어갈 수 있어요.'],
  '금감원 제출': ['금융감독원에 자료를 제출했어요', '환급금 결정 후 진행 상태를 안내해 드려요.'],
  '환급 완료': ['환급금 지급이 확인됐어요', '환급 절차가 종료됐어요.'],
  '배상 승인': ['자율배상이 승인됐어요', '신청 진행 현황에서 배상금 지급 상태를 확인할 수 있어요.'],
  '배상 대기': ['배상금 입금을 기다리고 있어요', '입금이 확인되면 배상 완료로 표시돼요.'],
  '배상 완료': ['배상금 입금이 확인됐어요', '자율배상 절차가 종료됐어요.'],
  '반려': ['신청이 반려됐어요', '신청 진행 현황에서 처리 결과를 확인해 주세요.'],
  '철회': ['신청이 철회됐어요', '해당 신청 절차가 종료됐어요.'],
  '서류 확인 중': ['제출한 서류를 확인하고 있어요', '서류 확인이 끝나면 신청하신 절차가 시작돼요.'],
  '보완 필요': ['추가 서류를 제출해 주세요', '요청된 서류를 제출해 주시면 확인 후 심사를 이어갈게요.'],
  '보완 서류 확인 중': [
    '제출한 보완 서류를 확인하고 있어요',
    '추가로 확인할 내용이 있으면 신청 진행 현황에서 안내해 드릴게요.',
  ],
  '종료 여부 확인 중': [
    '신청 종료 여부를 확인하고 있어요',
    '재신청 가능 여부가 확인되면 안내해 드릴게요.',
  ],
  '자율배상 신청 종료': ['자율배상 서류 제출 기한이 지났어요', '종료된 절차와 다시 신청할 수 있는지 확인해 주세요.'],
  '처리 완료': ['신청하신 절차가 완료되었어요', '환급과 자율배상 결과를 확인해 주세요.'],
  '신청 종료': ['신청하신 절차가 종료되었어요', '처리 결과와 제출한 서류를 확인해 주세요.'],
  '환급금 확정': ['피해환급금이 결정되었어요', '금융감독원의 결정 통지를 확인해 주세요.'],
  '배상 결과 확정': ['자율배상 결과가 확정되었어요', '심사 결과와 지급 상태를 확인해 주세요.'],
  '배상 불승인': ['자율배상 심사가 완료되었어요', '심사 결과와 안내 사유를 확인해 주세요.'],
  '자율배상 신청 반려': ['자율배상 신청이 반려되었어요', '반려 사유와 다시 신청할 수 있는지 확인해 주세요.'],
  '추가 신청 접수': [
    '추가 신청이 접수됐어요',
    '추가한 절차의 서류를 확인하는 동안 기존 절차도 계속 진행돼요.',
  ],
}

const historyImages = `${import.meta.env.BASE_URL}images/history/`

function ReceiptBanner({ savedApplication, waitingAssignment }: { savedApplication: boolean; waitingAssignment: boolean }) {
  return (
    <section className="flex items-center justify-between gap-3 rounded-[14px] bg-[#f0f6fd] p-4">
      <div className="grid gap-[7px]">
        <p className="flex items-center gap-1.5 text-[13px] leading-[19px] font-bold text-[#0864ba]">
          <img src={`${historyImages}receipt-indicator.svg`} width={8} height={8} alt="" />
          접수 완료
        </p>
        <h2 className="text-[25px] leading-9 font-bold break-keep">
          {savedApplication ? '신청 서류가 접수됐어요' : <>신청이<br />접수되었어요</>}
        </h2>
        {!savedApplication && (
          <p className="text-sm leading-5 break-keep text-[#545d65]">
            제출하신 서류를 확인한 후<br />피해구제 절차를 진행할게요.
          </p>
        )}
        {waitingAssignment && (
          <p className="flex items-center gap-1.5 justify-self-start rounded-full bg-white px-2.5 py-1 text-[13px] font-bold text-[#5b6672]">
            <WaitingDots />
            담당자 배정을 기다리고 있어요
          </p>
        )}
      </div>
      <img src={`${historyImages}wibi-waiting.svg`} width={54} height={58} alt="" className="shrink-0" />
    </section>
  )
}

// 기다리는 중을 알리는 점 3개. 동작 줄이기 설정이면 깜빡이지 않는다
function WaitingDots() {
  return (
    <span aria-hidden="true" className="flex gap-[3px]">
      {[0, 200, 400].map((delay) => (
        <span
          key={delay}
          className="size-[5px] rounded-full bg-[#8a949e] motion-safe:animate-pulse"
          style={{ animationDelay: `${delay}ms` }}
        />
      ))}
    </span>
  )
}

function ProcedureTrack({
  procedure,
  point,
  onResult,
  customer = false,
}: {
  procedure: Procedure
  point: TrackPoint
  onResult?: () => void
  customer?: boolean
}) {
  const steps = customer ? customerStepLabels[procedure] : procedure === 'refund' ? refundSteps : compensationSteps
  const before = point.index < 0
  const waiting = Boolean(point.waiting)
  const arrived = point.index === steps.length - 1
  const mascot = arrived ? 'wibi-arrived' : point.attention ? 'wibi-waiting' : 'wibi-walking'
  const currentColor = point.attention ? 'text-[#c78326]' : 'text-[#1975ce]'
  const title = customer ? customerProcedureNames[procedure] : procedureNames[procedure]
  return (
    <section
      aria-label={title}
      className={`grid gap-2 rounded-xl border py-[14px] pr-[15px] pl-[17px] ${waiting ? 'border-[#d5dbe1] bg-[#f6f7f9]' : before ? 'border-[#e1e5e9] bg-white' : 'border-[#d8e1e9] bg-white'}`}
    >
      <div className="flex flex-wrap items-center justify-between gap-x-2 font-bold leading-[1.45]">
        <h3 className="text-[17px]">{title}</h3>
        {waiting ? (
          <p className="flex items-center gap-1.5 rounded-full bg-[#e6e9ed] px-2.5 py-0.5 text-[13px] text-[#4f5a65]">
            <WaitingDots />
            {point.label}
          </p>
        ) : (
          <p className={`text-[13px] ${before && !point.attention ? 'text-[#64717d]' : currentColor}`}>{point.label}</p>
        )}
      </div>
      {!point.endedEarly && <div className={`relative min-h-[110px] ${before && !waiting ? 'opacity-[0.82]' : ''}`}>
        <div
          aria-hidden="true"
          className={`absolute inset-x-0 top-0.5 h-[68px] rounded-xl ${waiting ? 'bg-[#e4e7eb]' : before ? 'bg-[#f4f5f7]' : 'bg-[#edf8fd]'}`}
        />
        {waiting && (
          <div aria-hidden="true" className="pointer-events-none absolute inset-x-0 top-[6px] z-10 flex justify-center">
            <span className="flex items-center gap-1 rounded-full bg-white/95 py-0.5 pr-3 pl-1 text-[12px] font-bold text-[#4f5a65] shadow-sm">
              <img src={`${historyImages}wibi-waiting.svg`} width={30} height={32} alt="" className="-my-1" />
              담당자가 배정되면 출발해요
            </span>
          </div>
        )}
        <div
          aria-hidden="true"
          className={`absolute top-[57px] h-[2.5px] ${before ? 'bg-[#dce1e6]' : 'bg-[#b6ccdf]'}`}
          style={{ insetInline: `${50 / steps.length}%` }}
        >
          <span
            className="block h-full bg-[#176fd1]"
            style={{ width: `${(Math.max(0, point.index) * 100) / (steps.length - 1)}%` }}
          />
        </div>
        <ol
          aria-label={`${title} 진행 단계`}
          className="relative grid"
          style={{ gridTemplateColumns: `repeat(${steps.length}, minmax(0, 1fr))` }}
        >
          {steps.map(([firstLine, secondLine], index) => {
            const current = index === point.index
            const finished = index < point.index || (current && arrived)
            const marker = finished
              ? 'completed'
              : current
                ? point.attention ? 'attention' : 'current'
                : before ? 'idle' : 'pending'
            const labelColor = current ? currentColor : finished ? 'text-[#41566f]' : waiting ? 'text-[#8a949e]' : before ? 'text-[#64717d]' : 'text-[#717d88]'
            return (
              <li
                key={`${firstLine}-${index}`}
                aria-current={current ? 'step' : undefined}
                className={`relative min-w-0 px-0.5 pt-[74px] text-center text-[12px] leading-[1.45] break-keep ${labelColor} ${current || finished ? 'font-bold' : ''}`}
              >
                {current && (
                  <img
                    src={`${historyImages}${mascot}.svg`}
                    width={54}
                    height={58}
                    alt=""
                    className="pointer-events-none absolute top-0 left-1/2 max-w-none -translate-x-1/2"
                  />
                )}
                <span className="pointer-events-none absolute top-[49.5px] left-1/2 grid -translate-x-1/2 place-items-center">
                  <img src={`${historyImages}stage-${marker}.svg`} width={17} height={17} alt="" />
                  {finished && (
                    <img src={`${historyImages}stage-check.svg`} width={12} height={12} alt="" className="absolute" />
                  )}
                </span>
                <span className="block">{firstLine}</span>
                <span className="block">{secondLine}</span>
              </li>
            )
          })}
        </ol>
      </div>}
      <p className={`text-sm leading-[1.45] break-keep ${before ? 'text-[#64717d]' : 'text-[#545d65]'}`}>{point.detail}</p>
      {onResult && (
        <button
          type="button"
          onClick={onResult}
          className="min-h-10 text-sm font-bold text-[#0864ba] focus-visible:outline-2"
        >
          {procedure === 'refund' ? '환급 결과 확인하기' : '심사 결과 확인하기'}{' '}
          <span aria-hidden="true">›</span>
        </button>
      )}
    </section>
  )
}

type Props = {
  item: ReliefCase
  activity?: CaseActivity
  onBack: () => void
  onExit: () => void
  onRequest: () => void
  onSupplement: () => void
  onSubmittedSupplement: () => void
  onMaterials: () => void
  onResult: (procedure: Procedure) => void
  onAdditional: () => void
  onContinue?: () => void
  supplementSection: ReactNode
  server?: {
    results: Procedure[]
    supplementSubmitted: boolean
    documents: ReactNode
    continueLabel?: string
  }
}

export function CaseDetailScreen({
  item,
  activity,
  onBack,
  onExit,
  onRequest,
  onSupplement,
  onSubmittedSupplement,
  onMaterials,
  onResult,
  onAdditional,
  onContinue,
  supplementSection,
  server,
}: Props) {
  const status = caseStatus(item, activity)
  const hasOpenRequest = canSubmitSupplement(item, activity)
  const received = status === '접수 완료'
  const repeatRequest = hasOpenRequest && item.request === 'repeat'
  const [heading, description] = repeatRequest
    ? ['추가로 확인이 필요한 서류가 있어요', '새롭게 요청된 자료만 제출해 주세요.']
    : statusHeadings[status] ?? [
        '피해구제 절차가 진행 중이에요',
        '신청하신 절차의 현재 단계와 필요한 조치를 확인해 주세요.',
      ]
  const supplement = server?.supplementSubmitted ?? Boolean(savedSupplement(item, activity))
  const targets: Procedure[] = item.supplementRequest?.targets ?? ['compensation']
  const targetLabel = targets.map((procedure) => procedureNames[procedure]).join(' · ')
  const deadline = item.supplementRequest?.dueAt === undefined ? requestDeadline : caseDate(item.supplementRequest.dueAt)
  const supplementPoint = {
    index: 1,
    label: '보완 필요',
    detail: '요청된 자료가 확인되면 심사를 이어서 진행해요.',
    attention: true,
  }
  const supplementReviewPoint = { index: 1, label: '보완 확인 중', detail: '추가로 제출하신 서류를 확인하고 있어요.' }
  const additional = activity?.additional?.procedure === item.offer ? item.offer : undefined
  const refund = additional === 'refund' ? 'review' : item.refund
  const compensation = additional === 'compensation' ? 'review' : item.compensation
  const compensationPoint =
    additional !== 'compensation' && hasOpenRequest && targets.includes('compensation')
      ? supplementPoint
      : additional !== 'compensation' && supplement && targets.includes('compensation')
        ? supplementReviewPoint
        : compensationPoints[compensation]
  const offer = !additional ? item.offer : undefined
  const retry = !server && (item.request === 'ended' || item.compensation === 'returned')
  const refundSubmitted = hasSubmittedProcedure(item, 'refund')
  const compensationSubmitted = hasSubmittedProcedure(item, 'compensation')
  const refundPoint = targets.includes('refund') && hasOpenRequest ? supplementPoint
    : targets.includes('refund') && supplement ? supplementReviewPoint : refundPoints[refund]
  const hasRefundResult = server?.results.includes('refund') ?? (!item.submission && (refund === 'paid' || refund === 'decided'))
  const hasCompensationResult = server?.results.includes('compensation') ?? (!item.submission && (
    compensation === 'paid' ||
    compensation === 'approved' ||
    compensation === 'declined' ||
    compensation === 'returned'
  ))
  const primary = hasOpenRequest
    ? { label: '보완 서류 제출하기', action: onSupplement }
    : supplement
      ? { label: '제출한 보완 서류 보기', action: onSubmittedSupplement }
      : offer && retry
        ? { label: '다시 신청하기', action: onAdditional }
        : hasRefundResult && status === '환급금 확정'
          ? { label: '환급 결과 확인하기', action: () => onResult('refund') }
          : hasCompensationResult && status !== '처리 완료'
            ? { label: '심사 결과 확인하기', action: () => onResult('compensation') }
            : { label: '신청 내역 보기', action: onBack }

  return (
    <ScreenLayout
      variant="menu"
      title="신청 진행 현황"
      onBack={onBack}
      hideScrollbar
      backIcon={<img src={`${historyImages}application-back.svg`} width={21} height={21} alt="" />}
      headerAction={
        <button
          type="button"
          aria-label="나가기"
          onClick={onExit}
          className="absolute right-1 grid size-11 place-items-center rounded-xl focus-visible:ring-2 focus-visible:ring-blue-600"
        >
          <img src={`${historyImages}application-close.svg`} width={22} height={22} alt="" />
        </button>
      }
      footer={
        <button type="button" className={`${applicationButton} -translate-y-px rounded-xl!`} onClick={primary.action}>
          {primary.label}
        </button>
      }
    >
      <div className="grid gap-3.5 px-5 py-6 min-[390px]:px-6">
        {received ? (
          <ReceiptBanner savedApplication={Boolean(item.submission)} waitingAssignment={Boolean(server)} />
        ) : (
          <>
            <div className="grid gap-2">
              <h2 className="text-[25px] leading-[1.5] font-bold break-keep">{heading}</h2>
              <p className="text-sm leading-[1.5] break-keep text-[#545d65]">{description}</p>
            </div>
            <CaseFacts
              item={item}
              className="bg-[#f7f9fb] [&_dd]:font-medium [&_dl]:gap-2 [&_dl]:leading-[1.5]"
            />
          </>
        )}
        {received && (item.submission || server) && <CaseFacts item={item} />}
        {hasOpenRequest && (
          <section className="grid gap-2 rounded-xl border border-[#f2dcc0] bg-[#fff6e9] p-4 text-sm leading-[1.5] text-[#545d65]">
            <h3 className="text-base font-bold text-[#a86517]">
              {targetLabel} · {repeatRequest ? '재보완 요청' : '추가 서류 요청'}
            </h3>
            <p>요청 서류와 제출 기한을 확인해 주세요.</p>
            <dl className="flex items-center justify-between gap-2">
              <dt className="text-[13px]">제출 기한</dt>
              <dd className="font-bold text-[#a86517]">{deadline}</dd>
            </dl>
            <button
              type="button"
              onClick={onRequest}
              className="relative justify-self-start font-bold text-[#0864ba] before:absolute before:-inset-y-3 before:inset-x-0 focus-visible:outline-2"
            >
              요청 상세 확인하기 <span aria-hidden="true">›</span>
            </button>
          </section>
        )}
        {item.request === 'ended' && !additional && (
          <HistoryNotice title="자율배상 신청 종료" tone="warning">
            제출 기한 {requestDeadline}이 지나 기존 자율배상 신청이 종료되었어요.
          </HistoryNotice>
        )}
        {!repeatRequest && (
          <div className="flex items-center justify-between gap-2 leading-[25px]">
            <p className="text-[17px] font-medium">절차별 진행</p>
            {received && <p className="text-xs text-[#64717d]">{server ? '담당자 배정 후 시작' : '서류 확인 후 시작'}</p>}
          </div>
        )}
        {server ? applicationProcedures.map((procedure) => {
          const status = item.procedureStatuses?.[procedure]
          const hasResult = procedure === 'refund' ? hasRefundResult : hasCompensationResult
          return status && <ProcedureTrack key={procedure} customer procedure={procedure}
            point={customerTrackPoint(procedure, status)} onResult={hasResult ? () => onResult(procedure) : undefined} />
        }) : <>
          <ProcedureTrack procedure="refund" point={refundSubmitted ? refundPoint : notSubmitted}
            onResult={hasRefundResult ? () => onResult('refund') : undefined} />
          <ProcedureTrack procedure="compensation" point={compensationSubmitted ? compensationPoint : notSubmitted}
            onResult={hasCompensationResult ? () => onResult('compensation') : undefined} />
        </>}
        {onContinue && (
          <button type="button" onClick={onContinue} className="min-h-11 justify-self-start rounded-md px-1 text-sm font-bold text-[#0864ba] underline underline-offset-4 focus-visible:outline-2">
            {server?.continueLabel ?? '자율배상 이어서 준비하기'}
          </button>
        )}
        {server && offer && !retry && (
          <button type="button" onClick={onAdditional} className="min-h-11 justify-self-start rounded-md px-1 text-sm font-bold text-[#0864ba] underline underline-offset-4 focus-visible:outline-2">
            {procedureNames[offer]} 추가 신청
          </button>
        )}
        {applicationProcedures.map((procedure) => {
          const packet = item.submission?.testPackages?.[procedure]
          return packet && (
            <ApplicationPdfActions
              key={procedure}
              procedure={procedure}
              packet={packet}
              receiptNumber={item.submission?.receiptNumber}
            />
          )
        })}
        {server?.documents}
        <button
          type="button"
          onClick={onMaterials}
          className="flex min-h-13 items-center justify-between gap-2 rounded-[10px] border border-[#d8e1e9] px-4 text-left text-[15px] font-medium hover:bg-[#f9fcff] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0]"
        >
          제출한 신청서 및 서류 보기 <span aria-hidden="true" className="text-xl font-normal text-[#0864ba]">›</span>
        </button>
        {supplementSection}
      </div>
    </ScreenLayout>
  )
}