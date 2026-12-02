'use client'

import { lazy, Suspense, useEffect, useState } from 'react'
import { Provider, useDispatch, useSelector } from 'react-redux'
import axios from 'axios'
import { applicationProcedures, restoreDraft, slice, store, type Draft, type SaveApplicationDraft, type Submission } from './application'
import { WorkspaceDialog } from './components/WorkspaceDialog'
import { NavigationContext, type ModalId, type ScreenId } from './navigation'
import { AllAccountsScreen } from './screens/bank/AllAccountsScreen'
import { ApplicationCompleteScreen } from './screens/relief-application/application/ApplicationCompleteScreen'
import { ApplicationEligibilityScreen } from './screens/relief-application/application/ApplicationEligibilityScreen'
import { ApplyScreen } from './screens/relief-application/application/ApplyScreen'
import type { TestPackages } from './screens/relief-application/application/submissionDocuments'
import { CustomerSupportScreen } from './screens/bank/CustomerSupportScreen'
import { EditProfileScreen } from './screens/profile/EditProfileScreen'
import { HomeScreen } from './screens/bank/HomeScreen'
import { ProfileScreen } from './screens/profile/ProfileScreen'
import { ReliefApplicationStartScreen } from './screens/relief-application/ReliefApplicationStartScreen'
import { ResponseCenterScreen } from './screens/relief-application/ResponseCenterScreen'
import './theme.scss'

const ApplicationHistoryFlow = lazy(() => import('./screens/relief-application/cases/ApplicationHistoryFlow'))

const api = axios.create({ baseURL: '/', timeout: 10000 })
const storageKey = 'withone-demo'
const responseCenterPinKey = 'withwon-response-center-pinned'
const newReceiptNumber = () => `WO-${crypto.randomUUID().slice(0, 12).toUpperCase()}`

function readSubmissions(data: { submissions?: Submission[]; submitted?: boolean } | null): Submission[] {
  if (Array.isArray(data?.submissions)) return data.submissions
  return data?.submitted ? [{ submittedAt: null }] : []
}

function Workspace() {
  const draft = useSelector((s: ReturnType<typeof store.getState>) => s.application)
  const dispatch = useDispatch()
  const update = (value: Partial<Draft>) => dispatch(slice.actions.update(value))
  const [screen, setScreen] = useState<ScreenId>('home')
  const [easyHome, setEasyHome] = useState(false)
  const [balanceHidden, setBalanceHidden] = useState(true)
  const [responseCenterPinned, setResponseCenterPinned] = useState(false)
  const [history, setHistory] = useState<ScreenId[]>([])
  const [modal, setModal] = useState<ModalId>('')
  const [toast, setToast] = useState('')
  const [savedDraft, setSavedDraft] = useState<Draft | null>(null)
  const [submissions, setSubmissions] = useState<Submission[]>([])
  const [phone, setPhone] = useState('010-0000-1234')
  const [lastResultId, setLastResultId] = useState<string>()
  useEffect(() => {
    try {
      setResponseCenterPinned(localStorage.getItem(responseCenterPinKey) === 'true')
      const data = JSON.parse(localStorage.getItem(storageKey) || 'null')
      if (data) {
        if (data.draft) update(restoreDraft(data.draft))
        const savedApplication =
          data.savedDraft === undefined && data.saved && (!data.submitted || data.draft?.step < 10)
            ? data.draft
            : data.savedDraft
        if (savedApplication) setSavedDraft(restoreDraft(savedApplication))
        setSubmissions(readSubmissions(data))
        setPhone(data.phone || '010-0000-1234')
      }
    } catch {
      setToast('저장한 내용을 불러오지 못했어요.')
    }
    api.get('/demo-information.json').catch(() => undefined)
  }, [])
  useEffect(() => {
    if (toast) {
      const timer = setTimeout(() => setToast(''), 3500)
      return () => clearTimeout(timer)
    }
  }, [toast])
  const go = (next: ScreenId) => {
    setHistory((h) => [...h, screen])
    setScreen(next)
  }
  const saveResponseCenterPin = (pinned: boolean) => {
    setResponseCenterPinned(pinned)
    try {
      if (pinned) localStorage.setItem(responseCenterPinKey, 'true')
      else localStorage.removeItem(responseCenterPinKey)
    } catch {
      // The shortcut still works for the current session if storage is unavailable.
    }
  }
  const back = () => {
    if (screen === 'apply' && draft.privacyConsent && draft.step > 2) {
      update({ step: draft.step - 1 })
    } else {
      setScreen(history[history.length - 1] || 'home')
      setHistory((h) => h.slice(0, -1))
    }
  }
  const persist = (
    extra: Record<string, unknown> = {},
    saveRecord?: (submissions: Submission[]) => Submission | undefined,
    remainingDraft?: (submission: Submission) => Draft | null,
    draftToSave = draft,
  ) => {
    const time = new Date().toLocaleString('ko-KR')
    try {
      const stored = localStorage.getItem(storageKey)
      let previousData: Record<string, unknown> | null = null
      let storedSubmissions = submissions
      try {
        const data = JSON.parse(stored || 'null')
        previousData = data
        storedSubmissions = readSubmissions(data)
      } catch {
        // A new save can replace an unreadable workspace.
      }
      const submission = saveRecord?.(storedSubmissions)
      if (saveRecord && !submission) {
        setSubmissions(storedSubmissions)
        setToast('신청 기록이 변경됐어요. 현재 내용을 다시 확인해 주세요.')
        return false
      }
      const nextSubmissions = submission
        ? storedSubmissions.some((item) => item.receiptNumber === submission.receiptNumber)
          ? storedSubmissions.map((item) => item.receiptNumber === submission.receiptNumber ? submission : item)
          : [submission, ...storedSubmissions]
        : storedSubmissions
      const nextSavedDraft = remainingDraft && submission ? remainingDraft(submission) : screen === 'apply' ? draftToSave : savedDraft
      localStorage.setItem(
        storageKey,
        JSON.stringify({
          ...previousData,
          draft: draftToSave,
          saved: time,
          savedDraft: nextSavedDraft,
          submitted: nextSubmissions.length > 0,
          submissions: nextSubmissions,
          phone,
          ...extra,
        }),
      )
      setSubmissions(nextSubmissions)
      setSavedDraft(nextSavedDraft)
      return true
    } catch {
      setToast('브라우저 저장 공간이 부족해 저장하지 못했어요.')
      return false
    }
  }
  const save: SaveApplicationDraft = (next = draft, showConfirmation = true) => {
    if (!persist({}, undefined, undefined, next)) return false
    if (showConfirmation) setToast('이 브라우저에 임시 저장했어요.')
    return true
  }
  const start = () => {
    dispatch(slice.actions.reset(newReceiptNumber()))
    go('apply')
  }
  const resumeApplication = () => {
    if (!savedDraft) return
    update(savedDraft)
    go('apply')
  }
  const exitApplication = () => {
    const startIndex = history.lastIndexOf('reliefSubmission')
    if (startIndex >= 0) setHistory(history.slice(0, startIndex))
    setScreen('reliefSubmission')
    setModal('')
  }
  const currentSubmission = draft.documents.submissionId
    ? submissions.find((item) => item.receiptNumber === draft.documents.submissionId)
    : undefined
  const latestResult = submissions.find((item) => item.receiptNumber === lastResultId)
  const submissionOptions = (submission: Submission) => ({
    onContinue: submission.receiptNumber && savedDraft?.documents.submissionId === submission.receiptNumber
      ? resumeApplication
      : undefined,
    pendingCompensation: savedDraft?.documents.submissionId === submission.receiptNumber
      ? Object.entries(savedDraft?.documents.supplements.compensation ?? {}).flatMap(([name, file]) => file ? [] : [name])
      : [],
  })

  const submitApplication = (packages: TestPackages, transactionCount: number, total: number) => {
    const now = new Date().toISOString()
    const receiptNumber = draft.documents.submissionId ?? newReceiptNumber()
    const save = (records: Submission[]): Submission | undefined => {
      const previous = records.find((item) => item.receiptNumber === receiptNumber)
      if (applicationProcedures.some((key) => previous?.testPackages?.[key] && packages[key])) return
      const testPackages = { ...previous?.testPackages, ...packages }
      const sharedEvidence = new Set(
        Object.values(testPackages).flatMap((item) => item.attachments.map(({ file }) => file.id)),
      )
      return {
        ...previous,
        submittedAt: previous?.submittedAt ?? now,
        receiptNumber,
        testPackages,
        progress: { refund: 'review', compensation: 'review', ...previous?.progress },
        summary: {
          procedures: Object.keys(testPackages),
          transactionCount,
          total,
          documentCount: sharedEvidence.size,
        },
      }
    }
    const remainingDraft = ({ testPackages }: Submission) => testPackages?.refund && testPackages.compensation
      ? null
      : { ...draft, step: 8, documents: { ...draft.documents, submissionId: receiptNumber } }
    if (persist({}, save, remainingDraft)) {
      setLastResultId(receiptNumber)
      setScreen('complete')
    }
  }

  function renderScreen() {
    switch (screen) {
      case 'home':
        return (
          <HomeScreen
            easy={easyHome}
            setEasy={setEasyHome}
            balanceHidden={balanceHidden}
            setBalanceHidden={setBalanceHidden}
            notify={setToast}
          />
        )
      case 'allAccounts':
        return (
          <AllAccountsScreen
            easy={easyHome}
            balanceHidden={balanceHidden}
            setBalanceHidden={setBalanceHidden}
            notify={setToast}
          />
        )
      case 'menu':
        return (
          <CustomerSupportScreen
            easy={easyHome}
            notify={setToast}
            responseCenterPinned={responseCenterPinned}
            setResponseCenterPinned={saveResponseCenterPin}
          />
        )
      case 'responseCenter':
        return <ResponseCenterScreen easy={easyHome} notify={setToast} />
      case 'reliefSubmission':
        return (
          <ReliefApplicationStartScreen
            start={() => go('applicationEligibility')}
            resume={savedDraft ? resumeApplication : undefined}
          />
        )
      case 'applicationEligibility':
        return <ApplicationEligibilityScreen start={start} />
      case 'submissionHistory':
      case 'applicationExamples':
        return (
          <Suspense fallback={
            <div role="status" className="grid h-full place-items-center bg-white text-sm text-[#545d65]">
              신청 내역을 불러오고 있어요.
            </div>
          }>
            <ApplicationHistoryFlow
              key={screen}
              submissions={submissions}
              submissionOptions={submissionOptions}
              showExamples={screen === 'applicationExamples'}
            />
          </Suspense>
        )
      case 'apply':
        return (
          <ApplyScreen
            draft={draft}
            update={update}
            save={save}
            submitApplication={submitApplication}
            submitted={currentSubmission?.testPackages ?? {}}
            phone={phone}
          />
        )
      case 'complete':
        return latestResult && (
          <ApplicationCompleteScreen submission={latestResult} {...submissionOptions(latestResult)} onBack={exitApplication} />
        )
      case 'profile':
        return <ProfileScreen phone={phone} />
      case 'editProfile':
        return (
          <EditProfileScreen
            persist={persist}
            setToast={setToast}
            phone={phone}
            setPhone={setPhone}
          />
        )
    }
  }

  return (
    <NavigationContext.Provider value={{ go, back, setModal }}>
      {renderScreen()}
      {toast && (
        <div
          role="status"
          className="absolute bottom-28 left-1/2 z-50 w-max max-w-[90%] -translate-x-1/2 rounded-xl bg-[#152b4d] px-5 py-3 text-center text-sm text-white shadow-lg"
        >
          {toast}
        </div>
      )}
      <WorkspaceDialog modal={modal} persist={persist} exitApplication={exitApplication} />
    </NavigationContext.Provider>
  )
}

export default function App() {
  return (
    <Provider store={store}>
      <div className="min-h-dvh bg-[#edf1f6] font-sans text-base text-[#152b4d]">
        <div className="relative mx-auto h-dvh max-h-[840px] w-full max-w-[420px]">
          <Workspace />
        </div>
      </div>
    </Provider>
  )
}
