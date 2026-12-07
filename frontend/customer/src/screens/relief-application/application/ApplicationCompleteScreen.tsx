import { applicationProcedures, displayReceiptNumber, procedureNames, steps, type Procedure, type Submission } from '@/application'
import { useNavigation } from '@/navigation'
import { HistoryFacts } from '../cases/HistoryLayout'
import { caseDate } from '../cases/caseHistory'
import { submittedSupplementFiles, SupplementFiles } from '../supplement/CaseSupplementSection'
import { ApplicationPdfActions } from './ApplicationPdfActions'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'
import { AttachmentPreview, mutedText, secondaryButton } from './DocumentAttachments'
import { Snapshot } from './DocumentForm'
import {
  applicationNames,
  refundRequirements,
  testDate,
  type SnapshotSection,
  type TestPackage,
} from './submissionDocuments'

export type SubmissionOptions = {
  onContinue?: () => void
  pendingCompensation?: string[]
}

const applicationDate = new Intl.DateTimeFormat('ko-KR', {
  dateStyle: 'medium',
  timeZone: 'Asia/Seoul',
})

function SubmittedProcedure({
  procedure,
  packet,
  receiptNumber,
}: {
  procedure: Procedure
  packet: TestPackage
  receiptNumber?: string
}) {
  const applicantSignature: SnapshotSection = {
    title: '신청인 서명',
    items: [
      { label: '신청일', value: applicationDate.format(new Date(packet.signature.signedAt)) },
      { label: '신청인', value: packet.signature.name },
      { label: '서명 또는 인', value: '서명 완료' },
    ],
  }
  return (
    <>
      <p className="text-sm font-bold text-[#146450]">제출 완료</p>
      <p className={mutedText}>{testDate.format(new Date(packet.submittedAt))}</p>
      <ApplicationPdfActions procedure={procedure} packet={packet} receiptNumber={receiptNumber} />
      <details className="space-y-3 rounded-xl bg-[#f4f7fa] p-3">
        <summary className="cursor-pointer text-sm font-bold text-[#1264ad]">
          제출 내용과 서명 보기
        </summary>
        {packet.forms.map(({ title, sections }) => (
          <section key={title} className="space-y-2">
            <h4 className="text-sm font-bold">{title}</h4>
            <Snapshot
              sections={
                procedure === 'refund'
                  ? [
                      ...sections.filter((section) => section.title !== refundRequirements.title),
                      applicantSignature,
                      ...sections.filter((section) => section.title === refundRequirements.title),
                    ]
                  : sections
              }
            />
          </section>
        ))}
        {procedure === 'compensation' && (
          <p className={mutedText}>
            작성일 및 서명 · {testDate.format(new Date(packet.signature.signedAt))} ·{' '}
            {packet.signature.name}
          </p>
        )}
        <ul className="list-disc space-y-1 pl-5 text-xs text-[#545d65]">
          {packet.signature.consents.map((consent) => (
            <li key={consent}>{consent}</li>
          ))}
        </ul>
        {packet.attachments.map(({ title, file }) => (
          <div key={title} className="space-y-1">
            <h4 className="text-sm font-bold">{title}</h4>
            <AttachmentPreview file={file} />
          </div>
        ))}
      </details>
    </>
  )
}

export function ApplicationCompleteScreen({
  submission,
  onContinue,
  pendingCompensation = [],
  onBack,
  onViewDocuments,
  onViewProgress,
  totalSteps = steps.length,
}: SubmissionOptions & { submission: Submission; onBack: () => void; onViewDocuments?: () => void; onViewProgress?: () => void; totalSteps?: number }) {
  const { go } = useNavigation()
  const procedures = applicationProcedures.filter((procedure) => submission.summary?.procedures.includes(procedure))

  return (
    <ApplicationStepLayout
      step={totalSteps}
      totalSteps={totalSteps}
      title="신청이 접수됐어요"
      onBack={onBack}
      footer={
        <div className="space-y-2">
          {onContinue && (
            <button type="button" className={applicationButton} onClick={onContinue}>
              자율배상 이어서 준비하기
            </button>
          )}
          <button
            type="button"
            className={onContinue ? `${secondaryButton} w-full` : applicationButton}
            onClick={onViewProgress ?? (() => go('submissionHistory'))}
          >
            신청 진행 현황 보기
          </button>
          {onViewDocuments && (
            <button type="button" className={`${secondaryButton} w-full`} onClick={onViewDocuments}>
              신청서 및 제출 파일 확인
            </button>
          )}
        </div>
      }
    >
      <div className="space-y-3">
        <section className="space-y-3 rounded-xl bg-[#f0f6fd] p-4" aria-label="접수 정보">
          <p className="text-sm font-bold text-[#0864ba]">접수 완료</p>
          <HistoryFacts rows={[
            ...(submission.receiptNumber ? [['접수번호', displayReceiptNumber(submission.receiptNumber)] as const] : []),
            ...(submission.submittedAt ? [['접수일', caseDate(submission.submittedAt)] as const] : []),
            ...(procedures.length ? [['신청 유형', procedures.map((procedure) => procedureNames[procedure]).join(' · ')] as const] : []),
          ]} />
          <p className={mutedText}>제출한 서류와 피해 거래의 심사 진행 상황은 신청 진행 현황에서 확인할 수 있어요.</p>
        </section>
        {!onViewDocuments && (
          <>
            <SubmittedApplicationContent submission={submission} pendingCompensation={pendingCompensation} />
            <section aria-label="보완 자료" className="space-y-2 rounded-xl border border-[#e0e8ef] p-4">
              <h3 className="text-sm font-bold text-[#203b57]">보완 자료</h3>
              <SupplementFiles files={submittedSupplementFiles(submission)} />
            </section>
          </>
        )}
      </div>
    </ApplicationStepLayout>
  )
}

export function SubmittedApplicationContent({
  submission,
  pendingCompensation = [],
}: Pick<SubmissionOptions, 'pendingCompensation'> & { submission: Submission }) {
  return (
    <div className="space-y-3">
      {applicationProcedures.map((procedure) => {
        const packet = submission.testPackages?.[procedure]
        const legacy = !submission.testPackages && submission.summary?.procedures.includes(procedure)
        return (
          <section key={procedure} className="space-y-2 rounded-2xl border border-[#e0e8ef] bg-white p-4">
            <h3 className="font-bold break-keep text-[#203b57]">{applicationNames[procedure]}</h3>
            {packet ? (
              <SubmittedProcedure
                procedure={procedure}
                packet={packet}
                receiptNumber={submission.receiptNumber}
              />
            ) : (
              <p className={mutedText}>
                {legacy
                  ? '이전 제출 기록'
                  : submission.testPackages
                    ? '미제출'
                    : '이전 기록에서 세부 결과를 확인할 수 없어요.'}
              </p>
            )}
            {submission.testPackages && !packet && procedure === 'compensation' && pendingCompensation.length > 0 && (
              <p className="text-sm font-bold text-[#a23a19]">
                서류 보완 필요 · {pendingCompensation.join(', ')}
              </p>
            )}
          </section>
        )
      })}
    </div>
  )
}
