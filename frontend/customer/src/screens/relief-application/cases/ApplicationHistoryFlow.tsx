import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { Procedure, Submission } from '@/application'
import { useNavigation } from '@/navigation'
import { SubmittedApplicationContent, type SubmissionOptions } from '../application/ApplicationCompleteScreen'
import {
  CaseAdditionalComplete,
  CaseAdditionalForm,
  CaseAdditionalReview,
  CasePledge,
} from '../additional-application/CaseAdditionalScreens'
import { CaseResultScreen } from '../results/CaseResultScreen'
import {
  CaseSupplementDetails,
  CaseSupplementForm,
  CaseSupplementHistory,
  CaseSupplementStatus,
} from '../supplement/CaseSupplementScreens'
import { CaseSupplementSection } from '../supplement/CaseSupplementSection'
import { CaseDetailScreen } from './CaseDetailScreen'
import { CaseMaterialScreen, CaseMaterialsScreen, type CaseMaterial } from './CaseMaterialsScreen'
import { HistoryButton, HistoryLayout } from './HistoryLayout'
import { SubmissionExamplesScreen, SubmissionHistoryScreen } from './SubmissionHistoryScreen'
import {
  additionalApplicationReady,
  featuredExamples,
  getRecentCases,
  otherExamples,
  readCaseActivities,
  saveCaseActivity,
  saveCaseSupplement,
  savedSupplement,
  type AdditionalAnswers,
  type CaseActivity,
  type ReliefCase,
  type SupplementSubmission,
} from './caseHistory'

type View =
  | {
      page:
        | 'detail'
        | 'request'
        | 'supplement'
        | 'supplemented'
        | 'requestHistory'
        | 'previousRequest'
        | 'materials'
        | 'additional'
        | 'review'
        | 'pledge'
        | 'additionalComplete'
    }
  | { page: 'result'; procedure: Procedure }
  | { page: 'material'; material: CaseMaterial }

const detail: View = { page: 'detail' }
const blankAnswers: AdditionalAnswers = { incident: '', story: '', directTransfer: '' }

export default function ApplicationHistoryFlow({ customerId, applicantName, submissions, submissionOptions, showExamples = false }: {
  customerId: number
  applicantName: string
  submissions: Submission[]
  submissionOptions: (submission: Submission) => SubmissionOptions
  showExamples?: boolean
}) {
  const { back: exitHistory } = useNavigation()
  const [activities, setActivities] = useState(() => readCaseActivities(customerId))
  const [selectedId, setSelectedId] = useState<string>()
  const [path, setPath] = useState<View[]>([])
  const [answers, setAnswers] = useState<AdditionalAnswers>(blankAnswers)
  const [agreed, setAgreed] = useState(false)
  const listFocus = useRef<HTMLElement | null>(null)
  const records = useMemo(() => getRecentCases(submissions), [submissions])
  const items = showExamples ? [...featuredExamples, ...otherExamples] : records
  const item = items.find(({ id }) => id === selectedId)
  const view = path.at(-1)

  useEffect(() => {
    if (!view) listFocus.current?.focus({ preventScroll: true })
  }, [view])

  const open = useCallback((item: ReliefCase) => {
    listFocus.current = document.activeElement instanceof HTMLElement ? document.activeElement : null
    setSelectedId(item.id)
    setPath([detail])
  }, [])

  function push(view: View) {
    setPath((previous) => [...previous, view])
  }

  function back() {
    setPath((previous) => previous.slice(0, -1))
  }

  function goToDetail() {
    setPath([detail])
  }

  function save(id: string, patch: Partial<CaseActivity>) {
    try {
      setActivities(saveCaseActivity(customerId, id, patch))
      return true
    } catch {
      return false
    }
  }

  function renderCase(active: ReliefCase, view: View) {
    const activity = activities[active.id]
    const options = active.submission && submissionOptions(active.submission)
    const supplement = savedSupplement(active, activity)
    const offer = activity?.additional ? undefined : active.offer
    const showMaterials = () => push({ page: 'materials' })
    const showSupplemented = () => push({ page: 'supplemented' })
    const showRequest = () => push({ page: 'request' })
    const showSupplement = () => push({ page: 'supplement' })
    const showRequestHistory = () => push({ page: 'requestHistory' })
    const showMaterial = (material: CaseMaterial) => push({ page: 'material', material })
    const submitSupplement = (record: SupplementSubmission) => {
      try {
        const updated = saveCaseSupplement(customerId, active, record)
        if (!updated) return false
        setActivities(updated)
        return true
      } catch {
        return false
      }
    }
    const supplementSection = (
      <CaseSupplementSection
        item={active}
        activity={activity}
        onSubmit={submitSupplement}
        onLegacyFile={(file) => showMaterial({ kind: 'evidence', file, supplement: true })}
      />
    )
    const showAdditional = () => {
      if (!offer) return
      setAnswers(activity?.draft ?? { ...blankAnswers, incident: active.form?.incident ?? '' })
      setAgreed(false)
      push({ page: 'additional' })
    }

    switch (view.page) {
      case 'detail':
        return (
          <CaseDetailScreen
            item={active}
            activity={activity}
            onBack={back}
            onExit={exitHistory}
            onRequest={showRequest}
            onSupplement={showSupplement}
            onSubmittedSupplement={showSupplemented}
            onMaterials={showMaterials}
            onResult={(procedure) => push({ page: 'result', procedure })}
            onAdditional={showAdditional}
            onContinue={options?.onContinue}
            supplementSection={supplementSection}
          />
        )
      case 'request':
        return (
          <CaseSupplementDetails
            item={active}
            onBack={back}
            onApply={showSupplement}
            onHistory={showRequestHistory}
          />
        )
      case 'supplement':
        return (
          <CaseSupplementForm
            title={active.supplementRequest?.title}
            onBack={back}
            onSubmit={(record) => {
              if (!submitSupplement(record)) return false
              setPath([detail, { page: 'supplemented' }])
              return true
            }}
          />
        )
      case 'supplemented':
        return (
          <CaseSupplementStatus
            item={active}
            activity={activity}
            onBack={back}
            onCase={goToDetail}
            onFile={(file) => showMaterial({ kind: 'evidence', file, supplement: true })}
            onHistory={showRequestHistory}
          />
        )
      case 'requestHistory':
      case 'previousRequest':
        return (
          <CaseSupplementHistory
            item={active}
            activity={activity}
            onBack={back}
            previous={view.page === 'previousRequest'}
            onCurrent={supplement ? showSupplemented : showRequest}
            onPrevious={() => push({ page: 'previousRequest' })}
          />
        )
      case 'result':
        return (
          <CaseResultScreen
            item={active}
            procedure={view.procedure}
            onBack={back}
            onMaterials={showMaterials}
            onFinal={() => showMaterial({ kind: 'final', title: '확정 신청서' })}
            onRetry={active.compensation === 'returned' && offer ? showAdditional : undefined}
          />
        )
      case 'materials':
        if (active.submission?.testPackages && options) {
          return (
            <HistoryLayout
              title="제출 서류 확인"
              heading="제출한 신청서 및 서류"
              onBack={back}
              footer={<HistoryButton onClick={back}>확인</HistoryButton>}
            >
              <SubmittedApplicationContent submission={active.submission} pendingCompensation={options.pendingCompensation} />
              {supplementSection}
            </HistoryLayout>
          )
        }
        return (
          <CaseMaterialsScreen
            item={active}
            activity={activity}
            onBack={back}
            onOpen={showMaterial}
            onSupplement={showSupplemented}
          />
        )
      case 'material':
        return (
          <CaseMaterialScreen item={active} activity={activity} onBack={back} material={view.material} />
        )
      case 'additional':
        return (
          offer && (
            <CaseAdditionalForm
              item={active}
              procedure={offer}
              applicantName={applicantName}
              answers={answers}
              onBack={back}
              onChange={(next) => {
                setAnswers(next)
                setAgreed(false)
              }}
              onSave={() => save(active.id, { draft: answers })}
              onReview={() => push({ page: 'review' })}
            />
          )
        )
      case 'review':
        return (
          offer && (
            <CaseAdditionalReview
              item={active}
              procedure={offer}
              applicantName={applicantName}
              answers={answers}
              onBack={back}
              agreed={agreed}
              setAgreed={setAgreed}
              onPledge={() => push({ page: 'pledge' })}
              onSubmit={() => {
                if (!agreed || !additionalApplicationReady(offer, answers)) return false
                if (
                  !save(active.id, {
                    additional: { ...answers, applicantName, procedure: offer, submittedAt: new Date().toISOString() },
                    draft: undefined,
                  })
                )
                  return false
                setPath([detail, { page: 'additionalComplete' }])
                return true
              }}
            />
          )
        )
      case 'pledge':
        return <CasePledge onBack={back} />
      case 'additionalComplete':
        return <CaseAdditionalComplete item={active} activity={activity} onBack={goToDetail} />
    }
  }

  return (
    <>
      <div className="h-full" hidden={Boolean(item && view)}>
        {showExamples ? (
          <SubmissionExamplesScreen activities={activities} onOpen={open} onBack={exitHistory} />
        ) : (
          <SubmissionHistoryScreen records={records} activities={activities} onOpen={open} onBack={exitHistory} />
        )}
      </div>
      {item && view && (
        <div key={`${item.id}-${view.page}`} className="h-full">
          {renderCase(item, view)}
        </div>
      )}
    </>
  )
}
