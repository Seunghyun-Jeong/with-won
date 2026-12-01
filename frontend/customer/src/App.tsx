'use client'

import { useEffect, useRef, useState } from 'react'
import { Provider, useDispatch, useSelector } from 'react-redux'
import axios from 'axios'
import { evidenceDocuments, restoreDraft, selectedTransactions, slice, store, type Draft, type Submission } from './application'
import { WorkspaceDialog } from './components/WorkspaceDialog'
import { NavigationContext, type ModalId, type ScreenId } from './navigation'
import { AllAccountsScreen } from './screens/bank/AllAccountsScreen'
import { AdditionalApplicationCompleteScreen } from './screens/relief-application/additional-application/AdditionalApplicationCompleteScreen'
import { AdditionalApplicationFormScreen } from './screens/relief-application/additional-application/AdditionalApplicationFormScreen'
import { AdditionalApplicationReviewScreen } from './screens/relief-application/additional-application/AdditionalApplicationReviewScreen'
import { AdditionalApplicationScreen } from './screens/relief-application/additional-application/AdditionalApplicationScreen'
import { ApplicationCompleteScreen } from './screens/relief-application/application/ApplicationCompleteScreen'
import { ApplicationEligibilityScreen } from './screens/relief-application/application/ApplicationEligibilityScreen'
import { ApplicationFormScreen } from './screens/relief-application/application/ApplicationFormScreen'
import { ApplyScreen } from './screens/relief-application/application/ApplyScreen'
import { CaseDetailScreen } from './screens/relief-application/cases/CaseDetailScreen'
import { CompensationResultScreen } from './screens/relief-application/results/CompensationResultScreen'
import { CustomerSupportScreen } from './screens/bank/CustomerSupportScreen'
import { DocumentPreviewScreen } from './screens/relief-application/cases/DocumentPreviewScreen'
import { EditProfileScreen } from './screens/profile/EditProfileScreen'
import { FinalizedApplicationScreen } from './screens/relief-application/cases/FinalizedApplicationScreen'
import { HomeScreen } from './screens/bank/HomeScreen'
import { ProfileScreen } from './screens/profile/ProfileScreen'
import { RefundResultScreen } from './screens/relief-application/results/RefundResultScreen'
import { ReliefApplicationStartScreen } from './screens/relief-application/ReliefApplicationStartScreen'
import { ResponseCenterScreen } from './screens/relief-application/ResponseCenterScreen'
import { ResultScreen } from './screens/relief-application/results/ResultScreen'
import { SubmittedApplicationScreen } from './screens/relief-application/cases/SubmittedApplicationScreen'
import { SubmissionHistoryScreen } from './screens/relief-application/cases/SubmissionHistoryScreen'
import { SupplementRequestsScreen } from './screens/relief-application/supplement/SupplementRequestsScreen'
import { SupplementScreen } from './screens/relief-application/supplement/SupplementScreen'
import { SupplementStatusScreen } from './screens/relief-application/supplement/SupplementStatusScreen'
import './theme.scss'

const api = axios.create({ baseURL: '/', timeout: 10000 })
const storageKey = 'withone-demo'
const responseCenterPinKey = 'withwon-response-center-pinned'
const caseId = 'WO-2026-00128'
const fileValidationMessage = '파일 형식과 크기를 확인해 주세요.'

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
  const [saved, setSaved] = useState('')
  const [savedDraft, setSavedDraft] = useState<Draft | null>(null)
  const [submissions, setSubmissions] = useState<Submission[]>([])
  const [supplemented, setSupplemented] = useState(false)
  const [additional, setAdditional] = useState(false)
  const [supplementText, setSupplementText] = useState('')
  const [supplementFile, setSupplementFile] = useState('')
  const [phone, setPhone] = useState('010-0000-1234')
  const [fileTarget, setFileTarget] = useState('')
  const [fileError, setFileError] = useState('')
  const [preview, setPreview] = useState('')
  const [zoom, setZoom] = useState(100)
  const fileInput = useRef<HTMLInputElement>(null)
  useEffect(() => {
    try {
      setResponseCenterPinned(localStorage.getItem(responseCenterPinKey) === 'true')
      const data = JSON.parse(localStorage.getItem(storageKey) || 'null')
      if (data) {
        if (data.draft) update(restoreDraft(data.draft))
        setSaved(data.saved || '')
        const savedApplication =
          data.savedDraft === undefined && data.saved && (!data.submitted || data.draft?.step < 10)
            ? data.draft
            : data.savedDraft
        if (savedApplication) setSavedDraft(restoreDraft(savedApplication))
        setSubmissions(readSubmissions(data))
        setSupplemented(!!data.supplemented)
        setAdditional(!!data.additional)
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
    if (screen === 'apply' && draft.step > 2) update({ step: draft.step - 1 })
    else {
      setScreen(history[history.length - 1] || 'home')
      setHistory((h) => h.slice(0, -1))
    }
  }
  const persist = (extra: Record<string, unknown> = {}, submission?: Submission) => {
    const time = new Date().toLocaleString('ko-KR')
    try {
      const stored = localStorage.getItem(storageKey)
      let storedSubmissions = submissions
      try {
        storedSubmissions = readSubmissions(JSON.parse(stored || 'null'))
      } catch {
        // A new save can replace an unreadable workspace.
      }
      const nextSubmissions = submission ? [submission, ...storedSubmissions] : storedSubmissions
      const nextSavedDraft = submission ? null : screen === 'apply' ? draft : savedDraft
      localStorage.setItem(
        storageKey,
        JSON.stringify({
          draft,
          saved: time,
          savedDraft: nextSavedDraft,
          submitted: nextSubmissions.length > 0,
          submissions: nextSubmissions,
          supplemented,
          additional,
          phone,
          ...extra,
        }),
      )
      setSubmissions(nextSubmissions)
      setSavedDraft(nextSavedDraft)
      setSaved(time)
      return true
    } catch {
      setToast('브라우저 저장 공간이 부족해 저장하지 못했어요.')
      return false
    }
  }
  const save = () => {
    if (persist()) setToast('이 브라우저에 임시 저장했어요.')
  }
  const start = () => {
    dispatch(slice.actions.reset())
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
  const chooseFile = (target: string) => {
    setFileTarget(target)
    setFileError('')
    setToast((message) => message === fileValidationMessage ? '' : message)
    fileInput.current?.click()
  }
  const showDocument = (name: string) => {
    setPreview(name)
    setZoom(100)
    go('document')
  }
  const submitApplication = () => {
    const now = new Date()
    const selected = selectedTransactions(draft)
    const submission: Submission = {
      submittedAt: now.toISOString(),
      receiptNumber: `WO-DEMO-${now.getTime().toString(36).toUpperCase()}`,
      summary: {
        procedures: ['피해구제 신청'],
        transactionCount: selected.length,
        total: selected.reduce((sum, entry) => sum + entry.amount, 0),
        documentCount: evidenceDocuments.filter(({ name }) => draft.files[name]).length,
      },
    }
    if (persist({}, submission)) {
      setHistory((previous) => previous.at(-1) === 'applicationEligibility' ? previous.slice(0, -1) : previous)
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
        return <SubmissionHistoryScreen submissions={submissions} />
      case 'apply':
        return (
          <ApplyScreen
            draft={draft}
            update={update}
            save={save}
            submitApplication={submitApplication}
            chooseFile={chooseFile}
            phone={phone}
          />
        )
      case 'complete':
        return <ApplicationCompleteScreen submission={submissions[0]} />
      case 'detail':
        return (
          <CaseDetailScreen caseId={caseId} supplemented={supplemented} additional={additional} />
        )
      case 'requests':
        return <SupplementRequestsScreen caseId={caseId} supplemented={supplemented} />
      case 'supplement':
        return (
          <SupplementScreen
            persist={persist}
            setSupplemented={setSupplemented}
            supplementText={supplementText}
            setSupplementText={setSupplementText}
            supplementFile={supplementFile}
            chooseFile={chooseFile}
          />
        )
      case 'supplemented':
        return (
          <SupplementStatusScreen
            saved={saved}
            supplementText={supplementText}
            supplementFile={supplementFile}
            showDocument={showDocument}
          />
        )
      case 'result':
        return <ResultScreen caseId={caseId} />
      case 'refund':
        return <RefundResultScreen caseId={caseId} />
      case 'compensation':
        return <CompensationResultScreen caseId={caseId} />
      case 'submitted':
        return <SubmittedApplicationScreen caseId={caseId} showDocument={showDocument} />
      case 'form':
        return <ApplicationFormScreen draft={draft} update={update} />
      case 'fixed':
        return <FinalizedApplicationScreen draft={draft} caseId={caseId} />
      case 'document':
        return <DocumentPreviewScreen preview={preview} zoom={zoom} setZoom={setZoom} />
      case 'additional':
        return <AdditionalApplicationScreen update={update} />
      case 'additionalForm':
        return <AdditionalApplicationFormScreen draft={draft} update={update} save={save} />
      case 'additionalReview':
        return (
          <AdditionalApplicationReviewScreen
            draft={draft}
            update={update}
            persist={persist}
            setAdditional={setAdditional}
          />
        )
      case 'additionalComplete':
        return <AdditionalApplicationCompleteScreen caseId={caseId} />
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
      <input
        type="file"
        ref={fileInput}
        className="hidden"
        accept={screen === 'apply' ? '.jpg,.jpeg,.png,.pdf' : '.jpg,.jpeg,.png,.pdf,.mp3,.wav,.m4a'}
        aria-label="증빙 파일 선택"
        onChange={(e) => {
          const file = e.target.files?.[0]
          if (!file) return
          const ext = file.name.split('.').pop()?.toLowerCase() || ''
          const limit = ['jpg', 'jpeg', 'png'].includes(ext)
            ? 10
            : ext === 'pdf'
              ? 20
              : fileTarget === 'supplement' && ['mp3', 'wav', 'm4a'].includes(ext)
                ? 50
                : 0
          if (!limit || file.size > limit * 1024 * 1024) {
            setFileError('지원하지 않는 파일 형식이거나 허용 용량을 초과했어요.')
            setToast(fileValidationMessage)
          } else if (fileTarget === 'supplement') setSupplementFile(file.name)
          else
            update({
              files: {
                ...draft.files,
                [fileTarget]: `${file.name} · ${(file.size / 1024 / 1024).toFixed(1)}MB`,
              },
            })
          e.target.value = ''
        }}
      />
      {fileError && (
        <div
          role="alert"
          className="absolute bottom-24 left-1/2 z-30 w-[90%] -translate-x-1/2 rounded-xl border border-red-200 bg-white p-4 text-sm text-red-800"
        >
          <button
            className="float-right min-h-11 min-w-11"
            aria-label="오류 닫기"
            onClick={() => setFileError('')}
          >
            ×
          </button>
          {fileError}
        </div>
      )}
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
