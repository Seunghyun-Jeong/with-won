'use client'

import { lazy, Suspense, useEffect, useLayoutEffect, useState } from 'react'
import { Provider, useDispatch, useSelector } from 'react-redux'
import { applicationProcedures, restoreDraft, slice, store, type Draft, type SaveApplicationDraft, type Submission } from './application'
import { WorkspaceDialog } from './components/WorkspaceDialog'
import { useCustomerSession } from './customerSession'
import { NavigationContext, type ModalId, type ScreenId } from './navigation'
import { AccountHelpScreen } from './screens/auth/AccountHelpScreen'
import { CustomerLoginScreen } from './screens/auth/CustomerLoginScreen'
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

const publicScreens = new Set<ScreenId>([
  'home', 'menu', 'responseCenter', 'reliefSubmission',
  'login', 'signup', 'findId', 'resetPassword',
])
const responseCenterPinKey = 'withwon-response-center-pinned'
const defaultPhone = '010-0000-1234'
const newReceiptNumber = () => `WO-${crypto.randomUUID().slice(0, 12).toUpperCase()}`

function readSubmissions(data: { submissions?: Submission[]; submitted?: boolean } | null): Submission[] {
  if (Array.isArray(data?.submissions)) return data.submissions
  return data?.submitted ? [{ submittedAt: null }] : []
}

function Workspace() {
  const { checking, session, login, logout } = useCustomerSession()
  const customerId = session?.userId
  const storageKey = customerId === undefined ? undefined : `withone-demo:${customerId}`
  const draft = useSelector((s: ReturnType<typeof store.getState>) => s.application)
  const dispatch = useDispatch()
  const update = (value: Partial<Draft>) => dispatch(slice.actions.update(value))
  const [screen, setScreen] = useState<ScreenId>('home')
  const [easyHome, setEasyHome] = useState(false)
  const [balanceHidden, setBalanceHidden] = useState(true)
  const [responseCenterPinned, setResponseCenterPinned] = useState(false)
  const [history, setHistory] = useState<ScreenId[]>([])
  const [afterLogin, setAfterLogin] = useState<ScreenId | null>(null)
  const [modal, setModal] = useState<ModalId>('')
  const [toast, setToast] = useState('')
  const [savedDraft, setSavedDraft] = useState<Draft | null>(null)
  const [submissions, setSubmissions] = useState<Submission[]>([])
  const [phone, setPhone] = useState(defaultPhone)
  const [lastResultId, setLastResultId] = useState<string>()
  useEffect(() => {
    try {
      setResponseCenterPinned(localStorage.getItem(responseCenterPinKey) === 'true')
    } catch {
      // A browser without storage can still open the public menu.
    }
  }, [])
  useLayoutEffect(() => {
    dispatch(slice.actions.reset(''))
    setSavedDraft(null)
    setSubmissions([])
    setPhone(defaultPhone)
    setLastResultId(undefined)
    setBalanceHidden(true)
    if (!storageKey) return
    try {
      const data = JSON.parse(localStorage.getItem(storageKey) || 'null')
      if (data) {
        if (data.draft) dispatch(slice.actions.update(restoreDraft(data.draft)))
        const savedApplication =
          data.savedDraft === undefined && data.saved && (!data.submitted || data.draft?.step < 10)
            ? data.draft
            : data.savedDraft
        if (savedApplication) setSavedDraft(restoreDraft(savedApplication))
        setSubmissions(readSubmissions(data))
        setPhone(data.phone || defaultPhone)
      }
    } catch {
      setToast('저장한 내용을 불러오지 못했어요.')
    }
  }, [dispatch, storageKey])
  useLayoutEffect(() => {
    if (session || publicScreens.has(screen)) return
    setScreen('home')
    setHistory([])
    setAfterLogin(null)
    setModal('')
    setToast('로그인이 만료됐어요. 다시 로그인해 주세요.')
  }, [screen, session])
  useEffect(() => {
    if (toast) {
      const timer = setTimeout(() => setToast(''), 3500)
      return () => clearTimeout(timer)
    }
  }, [toast])
  const go = (next: ScreenId) => {
    if (checking && (next === 'login' || !publicScreens.has(next))) {
      setToast('로그인 상태를 확인하고 있어요.')
      return
    }
    if (next === 'login' && session) return
    if (!session && !publicScreens.has(next)) {
      setAfterLogin(next)
      setHistory((h) => [...h, screen])
      setScreen('login')
      return
    }
    setHistory((h) => [...h, screen])
    setScreen(next)
  }
  const finishLogin = () => {
    setToast('')
    setScreen(afterLogin ?? history.at(-1) ?? 'home')
    if (!afterLogin) setHistory((h) => h.slice(0, -1))
    setAfterLogin(null)
  }
  const signIn = async (loginId: string, password: string, signal: AbortSignal) => {
    await login(loginId, password, signal)
    finishLogin()
  }
  const signOut = () => {
    setScreen('home')
    setHistory([])
    setModal('')
    setAfterLogin(null)
    setToast('')
    void logout().catch(() => setToast('이 화면에서 로그아웃했어요. 서버 세션 종료는 확인하지 못했어요.'))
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
      if (screen === 'login') setAfterLogin(null)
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
    if (!storageKey) return false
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
    if (!session && !publicScreens.has(screen)) return null
    switch (screen) {
      case 'login':
        return <CustomerLoginScreen checking={checking} onLogin={signIn} />
      case 'signup':
      case 'findId':
      case 'resetPassword':
        return <AccountHelpScreen key={screen} screen={screen} />
      case 'home':
        return (
          <HomeScreen
            easy={easyHome}
            signedIn={Boolean(session)}
            checkingSession={checking}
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
            customerName={session?.profile.name}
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
            resume={session && savedDraft ? resumeApplication : undefined}
            signedIn={Boolean(session)}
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
            {session && <ApplicationHistoryFlow
              key={screen}
              customerId={session.userId}
              applicantName={session.profile.name}
              submissions={submissions}
              submissionOptions={submissionOptions}
              showExamples={screen === 'applicationExamples'}
            />}
          </Suspense>
        )
      case 'apply':
        return session && (
          <ApplyScreen
            draft={draft}
            update={update}
            save={save}
            submitApplication={submitApplication}
            submitted={currentSubmission?.testPackages ?? {}}
            phone={phone}
            applicantName={session.profile.name}
          />
        )
      case 'complete':
        return latestResult && (
          <ApplicationCompleteScreen submission={latestResult} {...submissionOptions(latestResult)} onBack={exitApplication} />
        )
      case 'profile':
        return session && <ProfileScreen phone={phone} name={session.profile.name} loginId={session.profile.loginId} onLogout={signOut} />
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
      <WorkspaceDialog modal={!session && !publicScreens.has(screen) ? '' : modal} persist={persist} exitApplication={exitApplication} />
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
