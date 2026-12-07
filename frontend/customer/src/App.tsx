'use client'

import { lazy, Suspense, useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { Provider, useDispatch, useSelector } from 'react-redux'
import { applicationProcedures, requireTransactionSelection, restoreDraft, slice, store, type Draft, type Procedure, type SaveApplicationDraft, type Submission } from './application'
import { WorkspaceDialog } from './components/WorkspaceDialog'
import { ScreenLayout } from './components/ScreenLayout'
import { button } from './components/ui'
import { customerApi, customerApiMessage, type ApiAccount, type ApplicationConfig } from './customerApi'
import { applicationTypes, draftRequest, latestDraftForm, ledgerTransactions, procedureFor, restoreServerDraft, syncDraftEvidence, uploadReviewedPdfs } from './customerApplication'
import { evidenceDraftRequest, evidenceTotalSteps, savedApplicationStep } from './screens/relief-application/application/evidenceApplication'
import { defaultCustomerContact, readCustomerContact, type CustomerContact } from './customerProfile'
import { useCustomerSession } from './customerSession'
import { NavigationContext, type ModalId, type ScreenId } from './navigation'
import type { CustomerEntry } from './routes'
import { NotFoundPage } from './screens/NotFoundPage'
import { AccountHelpScreen } from './screens/auth/AccountHelpScreen'
import { CustomerLoginScreen } from './screens/auth/CustomerLoginScreen'
import { AllAccountsScreen } from './screens/bank/AllAccountsScreen'
import { ApplicationCompleteScreen } from './screens/relief-application/application/ApplicationCompleteScreen'
import { ApplicationEligibilityScreen } from './screens/relief-application/application/ApplicationEligibilityScreen'
import { ApplyScreen } from './screens/relief-application/application/ApplyScreen'
import { type ReviewedPdfs, type TestPackages } from './screens/relief-application/application/submissionDocuments'
import { CustomerSupportScreen } from './screens/bank/CustomerSupportScreen'
import { EditProfileScreen } from './screens/profile/EditProfileScreen'
import { HomeScreen } from './screens/bank/HomeScreen'
import { ProfileScreen } from './screens/profile/ProfileScreen'
import { ReliefApplicationStartScreen } from './screens/relief-application/ReliefApplicationStartScreen'
import { ResponseCenterScreen } from './screens/relief-application/ResponseCenterScreen'
import './theme.scss'

const ApplicationHistoryFlow = lazy(() => import('./screens/relief-application/cases/ApplicationHistoryFlow'))
const CustomerCasesScreen = lazy(() => import('./screens/relief-application/cases/CustomerCasesScreen'))
const CustomerNotificationsScreen = lazy(() => import('./screens/relief-application/cases/CustomerNotificationsScreen'))

const publicScreens = new Set<ScreenId>([
  'home', 'menu', 'responseCenter', 'reliefSubmission',
  'login', 'signup', 'findId', 'resetPassword',
])
const responseCenterPinKey = 'withwon-response-center-pinned'
const newReceiptNumber = () => `WO-${crypto.randomUUID().slice(0, 12).toUpperCase()}`

function readSubmissions(data: { submissions?: Submission[]; submitted?: boolean } | null): Submission[] {
  if (Array.isArray(data?.submissions)) return data.submissions
  return data?.submitted ? [{ submittedAt: null }] : []
}

function readSavedDraft(data: { savedDraft?: Draft | null; draft?: Draft; saved?: unknown; submitted?: boolean } | null) {
  if (data?.savedDraft !== undefined) return data.savedDraft
  return data?.saved && data.draft && (!data.submitted || data.draft.step < 10) ? data.draft : null
}

function Workspace({ addressRoute }: { addressRoute: Exclude<CustomerEntry, { screen: 'notFound' }> }) {
  const { checking, session, login, logout, expire } = useCustomerSession()
  const accessToken = session?.accessToken
  const api = useMemo(() => accessToken && !accessToken.startsWith('local-demo.')
    ? customerApi(accessToken, () => expire(accessToken)) : undefined, [accessToken, expire])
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
  const savedReceipt = savedDraft?.documents?.submissionId
  const hasUnsubmittedSavedDraft = Boolean(savedDraft && (!savedReceipt ||
    !submissions.some(({ receiptNumber }) => receiptNumber === savedReceipt)))
  const [contact, setContact] = useState(defaultCustomerContact)
  const [lastResultId, setLastResultId] = useState<string>()
  const [serverResult, setServerResult] = useState<Submission>()
  const [accounts, setAccounts] = useState<ApiAccount[]>()
  const [accountsError, setAccountsError] = useState('')
  const [accountRetry, setAccountRetry] = useState(0)
  const [config, setConfig] = useState<ApplicationConfig>()
  const [serverContact, setServerContact] = useState<CustomerContact>()
  const [profileError, setProfileError] = useState('')
  const [profileRetry, setProfileRetry] = useState(0)
  const [busy, setBusy] = useState(false)
  const operation = useRef<symbol | null>(null)
  const activeToken = useRef(accessToken)
  activeToken.current = accessToken
  const [openIncident, setOpenIncident] = useState<number>()
  const [addressIncident, setAddressIncident] = useState<number>()
  const [unreadNotifications, setUnreadNotifications] = useState(false)
  const addressHandled = useRef(false)
  const applicant = { ...(api ? serverContact ?? { ...defaultCustomerContact, phone: '' } : contact), name: session?.profile.name ?? '' }
  const accountView = (accounts ?? []).map(({ accountNumber, balance }) => ({
    number: accountNumber, balance: Number(balance), title: '우리은행 계좌',
  }))
  const accountMessage = api && (accountsError || (!accounts ? '계좌를 불러오고 있어요.' : !accounts.length ? '등록된 계좌가 없어요.' : ''))
  const retryAccounts = accountsError ? () => setAccountRetry((count) => count + 1) : undefined
  const newApplicationTotal = api ? evidenceTotalSteps : undefined
  const applicationEntryFrom = history.at(-1) ?? 'reliefSubmission'

  useEffect(() => {
    if (!api) return
    const controller = new AbortController()
    setAccountsError('')
    api.accounts(controller.signal).then(setAccounts).catch((error: unknown) => {
      if (!controller.signal.aborted) setAccountsError(customerApiMessage(error))
    })
    return () => controller.abort()
  }, [api, accountRetry])

  // 홈 화면에 올 때마다 안 읽은 알림이 있는지 다시 본다. 알림 화면에서 읽고 돌아오면 표시가 사라진다.
  // 표시만 하는 기능이라 실패해도 화면을 막지 않고 표시를 끈다.
  useEffect(() => {
    if (!api || screen !== 'home') return
    const controller = new AbortController()
    api.notifications(controller.signal).then((items) => {
      if (!controller.signal.aborted) setUnreadNotifications(items.some((item) => !item.read))
    }).catch(() => {
      if (!controller.signal.aborted) setUnreadNotifications(false)
    })
    return () => controller.abort()
  }, [api, screen])

  useEffect(() => {
    if (!api) return
    const controller = new AbortController()
    setProfileError('')
    api.profile(controller.signal).then((value) => {
      if (!controller.signal.aborted) setServerContact(value)
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) setProfileError(customerApiMessage(error))
    })
    return () => controller.abort()
  }, [api, profileRetry])

  useEffect(() => {
    if (screen !== 'applicationStart' || !session) return
    const controller = new AbortController()
    const returnToEntry = () => {
      setHistory((previous) => previous.slice(0, -1))
      setScreen(applicationEntryFrom)
    }
    const nextScreen = applicationEntryFrom === 'reliefSubmission' ? 'applicationEligibility' : 'reliefSubmission'
    if (!api) {
      if (hasUnsubmittedSavedDraft) {
        returnToEntry()
        setModal('resumeDraft')
      } else {
        setScreen(nextScreen)
      }
      return
    }
    api.latestSavedDraft(controller.signal).then((latest) => {
      if (controller.signal.aborted) return
      if (latest) {
        returnToEntry()
        setModal('resumeDraft')
      } else {
        setScreen(nextScreen)
      }
    }).catch((error: unknown) => {
      if (controller.signal.aborted) return
      returnToEntry()
      setToast(customerApiMessage(error))
    })
    return () => controller.abort()
  }, [api, applicationEntryFrom, hasUnsubmittedSavedDraft, screen, session])
  useEffect(() => {
    try {
      setResponseCenterPinned(localStorage.getItem(responseCenterPinKey) === 'true')
    } catch {
      // A browser without storage can still open the public menu.
    }
  }, [])
  useLayoutEffect(() => {
    dispatch(slice.actions.reset(''))
    setModal('')
    setSavedDraft(null)
    setSubmissions([])
    setContact(defaultCustomerContact)
    setAccounts(undefined)
    setAccountsError('')
    setConfig(undefined)
    setServerContact(undefined)
    setProfileError('')
    setServerResult(undefined)
    setOpenIncident(undefined)
    operation.current = null
    setBusy(false)
    setLastResultId(undefined)
    setBalanceHidden(true)
    if (!storageKey) return
    try {
      const data = JSON.parse(localStorage.getItem(storageKey) || 'null')
      if (data) {
        const savedApplication = readSavedDraft(data)
        if (savedApplication) setSavedDraft(requireTransactionSelection(restoreDraft(savedApplication)))
        setSubmissions(readSubmissions(data))
        setContact(readCustomerContact(data))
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
  const go = useCallback((next: ScreenId, incidentFromAddress?: number) => {
    if (screen === 'applicationStart' && next === 'applicationStart') return
    if (checking && (next === 'login' || !publicScreens.has(next))) {
      setToast('로그인 상태를 확인하고 있어요.')
      return
    }
    if (next === 'login' && session) return
    if (next === 'submissionHistory' && screen !== 'notifications') setOpenIncident(undefined)
    if (next === 'submissionHistory') {
      setAddressIncident(incidentFromAddress)
    }
    if (!session && !publicScreens.has(next)) {
      setAfterLogin(next)
      setHistory((h) => [...h, screen])
      setScreen('login')
      return
    }
    setHistory((h) => [...h, screen])
    setScreen(next)
  }, [checking, screen, session])
  useLayoutEffect(() => {
    if (checking || addressHandled.current || addressRoute.screen === 'home') return
    addressHandled.current = true
    go(addressRoute.screen, addressRoute.incidentId)
  }, [addressRoute, checking, go])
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
    if (operation.current) return
    if (screen === 'apply' && draft.privacyConsent && draft.step > 2) {
      update({ step: draft.step - 1 })
    } else {
      if (screen === 'login') setAfterLogin(null)
      setScreen(history[history.length - 1] || 'home')
      setHistory((h) => h.slice(0, -1))
    }
  }
  const persist = (
    saveRecord?: (submissions: Submission[]) => Submission | undefined,
    remainingDraft?: (submission: Submission) => Draft | null,
    draftToSave = draft,
  ) => {
    if (!storageKey) return false
    try {
      const stored = localStorage.getItem(storageKey)
      let previousData: Record<string, unknown> | null = null
      let storedSubmissions = submissions
      let storedDraft = savedDraft
      try {
        const data = JSON.parse(stored || 'null')
        previousData = data
        storedSubmissions = readSubmissions(data)
        storedDraft = readSavedDraft(data)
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
      let nextSavedDraft = storedDraft
      if (remainingDraft && submission) {
        nextSavedDraft = remainingDraft(submission)
      } else if (screen === 'apply') {
        nextSavedDraft = draftToSave
      }
      localStorage.setItem(
        storageKey,
        JSON.stringify({
          ...previousData,
          draft: undefined,
          saved: undefined,
          savedDraft: nextSavedDraft,
          submitted: nextSubmissions.length > 0,
          submissions: nextSubmissions,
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
  const saveContact = async (next: CustomerContact) => {
    if (api) {
      return runRemote(async (current) => {
        const saved = await api.saveProfile(next)
        if (!current()) return
        setServerContact(saved)
        setToast('내정보를 저장했어요.')
      })
    }
    if (!storageKey) return false
    try {
      const stored = JSON.parse(localStorage.getItem(storageKey) || 'null')
      localStorage.setItem(storageKey, JSON.stringify({ ...stored, contact: next }))
      setContact(next)
      setToast('내정보를 저장했어요.')
      return true
    } catch {
      setToast('내정보를 저장하지 못했어요. 다시 시도해 주세요.')
      return false
    }
  }
  async function runRemote(action: (current: () => boolean) => Promise<void>, { reportErrorsInToast = true } = {}) {
    if (!api || operation.current) return false
    const marker = Symbol()
    operation.current = marker
    const current = () => activeToken.current === accessToken && operation.current === marker
    setBusy(true)
    try {
      await action(current)
      return current()
    } catch (error) {
      if (current()) {
        if (!reportErrorsInToast) throw error
        setToast(customerApiMessage(error))
      }
      return false
    } finally {
      if (current()) {
        operation.current = null
        setBusy(false)
      }
    }
  }

  async function getSetup() {
    if (!api) throw new Error('로그인이 필요해요.')
    const [settings, ledger, details] = await Promise.all([config ?? api.config(), accounts ?? api.accounts(), api.profile()])
    return { settings, ledger, details }
  }

  const save: SaveApplicationDraft = async (next = draft, showConfirmation = true) => {
    if (api) {
      const remote = next.remote
      if (!remote || !config) return false
      return runRemote(async (current) => {
        const detail = await api.detail(remote.incidentId)
        if (detail.version !== remote.version) throw new Error('서버의 초안이 변경됐어요. 목록에서 다시 열어 주세요.')
        const updatedDraft = detail.incidentStatus === 'DRAFT' && !next.evidenceIntake ? await syncDraftEvidence(api, next) : next
        const request = updatedDraft.evidenceIntake ? evidenceDraftRequest(updatedDraft, config, applicant)
          : draftRequest(updatedDraft, applicant, config, detail.incidentStatus !== 'DRAFT')
        const saved = await api.save(remote.incidentId, request)
        if (!current()) return
        update({ remote: { ...remote, version: saved.version }, documents: updatedDraft.documents })
        const selection = updatedDraft.refundAccountSelection
        if (selection?.kind === 'history' && !selection.account) {
          const savedDetail = await api.detail(remote.incidentId)
          if (!current()) return
          const account = latestDraftForm(savedDetail)?.refundAssetAccount
          if (savedDetail.version !== saved.version || !account?.accountInfo) {
            throw new Error('환급계좌를 확인하지 못했어요. 다시 시도해 주세요.')
          }
          update({ refundAccountSelection: { ...selection, account } })
        }
        if (showConfirmation) setToast('서버에 임시 저장했어요.')
      })
    }
    if (!persist(undefined, undefined, next)) return false
    if (showConfirmation) setToast('이 브라우저에 임시 저장했어요.')
    return true
  }
  const start = () => {
    if (api) {
      void runRemote(async (current) => {
        const { settings, ledger, details } = await getSetup()
        if (!current()) return
        setConfig(settings)
        setAccounts(ledger)
        setServerContact(details)
        dispatch(slice.actions.reset(newReceiptNumber()))
        setHistory((h) => [...h, 'applicationEligibility'])
        setScreen('apply')
      })
      return
    }
    dispatch(slice.actions.reset(newReceiptNumber()))
    setHistory((h) => [...h, 'applicationEligibility'])
    setScreen('apply')
  }

  const acceptConsent = () => {
    if (!api || !config || !accounts || !draft.documents.submissionId) return
    const settings = config
    const ledger = accounts
    const key = draft.documents.submissionId
    const procedures = draft.remote ? draft.procedures : applicationProcedures
    const evidenceIntake = draft.evidenceIntake ?? !draft.remote
    void runRemote(async (current) => {
      const forms = settings.consentForms.filter(({ consentType }) => consentType !== 'SUBMISSION')
      const initial = draft.remote ?? await api.create(procedures.map((procedure) => applicationTypes[procedure]), key)
      if (!current()) return
      update({ remote: { incidentId: initial.incidentId, version: initial.version, transactions: [] }, procedures, evidenceIntake })
      const [consent, entries] = await Promise.all([
        api.consent(initial.incidentId, forms), api.transactions(initial.incidentId),
      ])
      if (!current()) return
      update({
        step: Math.max(3, draft.step), privacyConsent: true, procedures,
        remote: { incidentId: initial.incidentId, version: consent.version, transactions: ledgerTransactions(entries, ledger) },
      })
    })
  }

  const resumeRemote = (incidentId?: number, followUp?: Procedure) => {
    if (!api) return Promise.resolve(false)
    return runRemote(async (current) => {
      const fromSavedDraft = incidentId === undefined
      const targetId = incidentId ?? (await api.latestSavedDraft())?.incidentId
      if (!current()) return
      if (targetId === undefined) throw new Error('임시저장본이 없어요. 새로 작성을 선택해 주세요.')
      const [{ settings, ledger, details }, original] = await Promise.all([getSetup(), api.detail(targetId)])
      if (fromSavedDraft && original.incidentStatus !== 'DRAFT') {
        throw new Error('이미 접수된 신청이에요. 신청하기를 다시 눌러 주세요.')
      }
      if (original.incidentStatus !== 'DRAFT' && !original.incidentTransactions.some(({ reviewStatus }) => reviewStatus !== 'REJECTED')) {
        throw new Error('접수된 건에 선택한 피해 거래가 없어 이어서 작성할 수 없어요.')
      }
      let detail = original
      const requested = followUp ? [followUp] : []
      for (const procedure of requested) {
        if (detail.applications.some(({ applicationType }) => procedureFor(applicationType) === procedure)) continue
        await api.addProcedure(targetId, applicationTypes[procedure], detail.version)
        detail = await api.detail(targetId)
      }
      const restored = await restoreServerDraft(api, detail, settings, ledger, { followUp })
      if (!current()) return
      setConfig(settings)
      setAccounts(ledger)
      setServerContact(details)
      update(restored)
      if (screen === 'submissionHistory') {
        setOpenIncident(targetId)
      }
      if (fromSavedDraft) setModal('')
      go('apply')
    })
  }

  const resumeApplication = () => {
    if (api) {
      void resumeRemote()
      return
    }
    if (!savedDraft) return
    update(savedDraft)
    setModal('')
    go('apply')
  }
  const exitApplication = () => {
    const returnToHistory = history.at(-1) === 'submissionHistory'
    const startIndex = returnToHistory ? history.length - 1 : history.lastIndexOf('reliefSubmission')
    if (startIndex >= 0) setHistory(history.slice(0, startIndex))
    if (screen === 'apply') dispatch(slice.actions.reset(''))
    setScreen(returnToHistory ? 'submissionHistory' : 'reliefSubmission')
    setModal('')
  }
  const discardApplication = () => {
    if (screen !== 'apply') {
      exitApplication()
      return
    }
    const incidentId = draft.evidenceIntake ? draft.remote?.incidentId : undefined
    if (api && incidentId !== undefined) {
      void runRemote(async (current) => {
        await api.deleteDraft(incidentId)
        if (current()) exitApplication()
      })
      return
    }
    if (!api && storageKey) {
      try {
        const stored = JSON.parse(localStorage.getItem(storageKey) ?? 'null')
        const persisted = readSavedDraft(stored)
        const discardingSavedDraft = persisted &&
          (persisted.documents?.submissionId ?? '') === (draft.documents.submissionId ?? '')
        if (discardingSavedDraft) {
          localStorage.setItem(storageKey, JSON.stringify({ ...stored, draft: undefined, saved: undefined, savedDraft: null }))
        }
        setSavedDraft(persisted && !discardingSavedDraft ? requireTransactionSelection(restoreDraft(persisted)) : null)
      } catch {
        setToast('임시저장본을 지우지 못했어요. 다시 시도해 주세요.')
        return
      }
    }
    exitApplication()
  }
  const currentSubmission = draft.documents.submissionId
    ? submissions.find((item) => item.receiptNumber === draft.documents.submissionId)
    : undefined
  const latestResult = api ? serverResult : submissions.find((item) => item.receiptNumber === lastResultId)
  const viewReceivedCase = () => {
    go('submissionHistory')
    setOpenIncident(latestResult?.incidentId)
  }
  const finishApplication = () => {
    dispatch(slice.actions.reset(''))
    setHistory([])
    setScreen('home')
  }
  const submissionOptions = (submission: Submission) => ({
    onContinue: submission.receiptNumber && savedDraft?.documents.submissionId === submission.receiptNumber
      ? resumeApplication
      : undefined,
    pendingCompensation: savedDraft?.documents.submissionId === submission.receiptNumber
      ? Object.entries(savedDraft?.documents.supplements.compensation ?? {}).flatMap(([name, file]) => file ? [] : [name])
      : [],
  })

  const submitApplication = async (packages: TestPackages, transactionCount: number, total: number, pdfs?: ReviewedPdfs) => {
    if (api && draft.remote && config) {
      const { incidentId, version } = draft.remote
      const settings = config
      await runRemote(async (current) => {
        setToast('')
        let detail = await api.detail(incidentId)
        const types = draft.procedures.map((procedure) => applicationTypes[procedure])
        const finish = (incidentNumber: string, submittedAt: string | null) => {
          if (!current()) return
          setServerResult({
            incidentId, receiptNumber: incidentNumber, submittedAt, testPackages: packages,
            summary: { procedures: draft.procedures.slice(), total, transactionCount, documentCount: detail.evidenceFiles.length },
          })
          setScreen('complete')
        }
        const isDraft = detail.incidentStatus === 'DRAFT'
        const expected = detail.applications.filter(({ applicationType }) =>
          types.includes(applicationType as (typeof types)[number]))
        if (expected.length === types.length && expected.every(({ status }) => status !== 'DRAFT')) {
          finish(detail.incidentNumber, detail.submittedAt)
          return
        }
        if (detail.version !== version) throw new Error('서버의 초안이 변경됐어요. 목록에서 다시 열어 주세요.')
        const consent = settings.consentForms.find(({ consentType }) => consentType === 'SUBMISSION')
        if (!consent) throw new Error('신청 동의서를 불러오지 못했어요.')
        const synced = isDraft && !draft.evidenceIntake ? await syncDraftEvidence(api, draft) : draft
        const request = synced.evidenceIntake ? evidenceDraftRequest(synced, settings, applicant)
          : draftRequest(synced, applicant, settings, !isDraft)
        const saved = await api.save(incidentId, { ...request, keepAsSavedDraft: false })
        if (!current()) return
        update({ remote: { ...draft.remote!, version: saved.version }, documents: synced.documents })
        const ids = saved.applications.filter(({ status, applicationType }) =>
          status === 'DRAFT' && types.includes(applicationType as (typeof types)[number])).map(({ applicationId }) => applicationId)
        if (ids.length !== types.length) throw new Error('신청 절차를 확인하지 못했어요.')
        if (isDraft && !synced.evidenceIntake && pdfs) {
          await uploadReviewedPdfs(api, incidentId, pdfs)
          if (!current()) return
          detail = await api.detail(incidentId)
        }
        if (!current()) return
        const result = await api.submit(incidentId, ids, saved.version, consent.consentVersion,
          `submit-${incidentId}-${ids.join('-')}-${synced.documents.submissionId}`)
        finish(result.incidentNumber, result.submittedAt)
      }, { reportErrorsInToast: !draft.evidenceIntake })
      return
    }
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
    if (persist(save, remainingDraft)) {
      setLastResultId(receiptNumber)
      setScreen('complete')
    }
  }

  function renderScreen() {
    if (!session && !publicScreens.has(screen)) return null
    const visibleScreen = screen === 'applicationStart' ? applicationEntryFrom : screen
    switch (visibleScreen) {
      case 'login':
        return <CustomerLoginScreen checking={checking} onLogin={signIn} />
      case 'signup':
      case 'findId':
      case 'resetPassword':
        return <AccountHelpScreen key={visibleScreen} screen={visibleScreen} />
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
            realAccount={api ? accountView[0] ?? null : undefined}
            accountMessage={accountMessage || undefined}
            onAccountRetry={retryAccounts}
            onNotifications={api ? () => go('notifications') : undefined}
            hasUnreadNotifications={Boolean(api) && unreadNotifications}
          />
        )
      case 'allAccounts':
        return (
          <AllAccountsScreen
            easy={easyHome}
            balanceHidden={balanceHidden}
            setBalanceHidden={setBalanceHidden}
            notify={setToast}
            realAccounts={api ? accountView : undefined}
            accountMessage={accountMessage || undefined}
            onAccountRetry={retryAccounts}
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
            start={() => go('applicationStart')}
            signedIn={Boolean(session)}
            checkingDraft={screen === 'applicationStart'}
          />
        )
      case 'applicationEligibility':
        return <ApplicationEligibilityScreen start={start} totalSteps={newApplicationTotal} busy={busy} />
      case 'notifications':
        return api && <Suspense fallback={<div role="status" className="p-5">알림을 불러오고 있어요.</div>}>
          <CustomerNotificationsScreen api={api} onIncident={(id) => {
            setOpenIncident(id)
            go('submissionHistory')
          }} />
        </Suspense>
      case 'submissionHistory':
      case 'applicationExamples':
        if (screen === 'submissionHistory' && addressIncident !== undefined && !api) return <NotFoundPage />
        return (
          <Suspense fallback={
            <div role="status" className="grid h-full place-items-center bg-white text-sm text-[#545d65]">
              신청 내역을 불러오고 있어요.
            </div>
          }>
            {api && screen === 'submissionHistory' ? <CustomerCasesScreen api={api} initialIncident={openIncident ?? addressIncident}
              onResume={resumeRemote} busy={busy} /> : session && <ApplicationHistoryFlow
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
            applicant={applicant}
            accounts={api ? accounts ?? [] : undefined}
            config={api ? config : undefined}
            onConsent={api ? acceptConsent : undefined}
            busy={busy}
            api={api}
          />
        )
      case 'complete':
        return latestResult && (
          <ApplicationCompleteScreen submission={latestResult} {...submissionOptions(latestResult)} onBack={exitApplication}
            totalSteps={draft.evidenceIntake ? evidenceTotalSteps : undefined}
            onViewProgress={latestResult.incidentId ? viewReceivedCase : undefined}
            onFinish={draft.evidenceIntake ? finishApplication : undefined} />
        )
      case 'profile':
        if (api && !serverContact) return <ScreenLayout title="내정보" variant="menu">
          <div className="space-y-4 p-5 text-sm" role="status">
            {profileError || '계정 정보를 불러오고 있어요.'}
            {profileError && <button className={button} onClick={() => setProfileRetry((value) => value + 1)}>다시 조회</button>}
          </div>
        </ScreenLayout>
        return session && <ProfileScreen contact={serverContact ?? contact} name={session.profile.name} loginId={session.profile.loginId} />
      case 'editProfile':
        return <EditProfileScreen contact={serverContact ?? contact} onSave={saveContact} server={Boolean(api)} />
    }
  }

  const activeModal = !session && (!publicScreens.has(screen) || modal === 'logout') ? '' : modal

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
      <WorkspaceDialog
        modal={activeModal}
        onClose={() => setModal('')}
        persist={() => save(undefined, false)}
        busy={busy}
        exitApplication={exitApplication}
        discardApplication={discardApplication}
        canSaveOnExit={screen === 'apply' && draft.privacyConsent && (!api || Boolean(draft.remote))}
        onLogout={signOut}
        onResumeDraft={resumeApplication}
        onStartNew={() => {
          setModal('')
          go('applicationEligibility')
        }}
        draftStage={savedApplicationStep(draft)}
      />
    </NavigationContext.Provider>
  )
}

export default function App({ addressRoute = { screen: 'home' } }: { addressRoute?: CustomerEntry } = {}) {
  return (
    <Provider store={store}>
      <div className="min-h-dvh bg-[#edf1f6] font-sans text-base text-[#152b4d]">
        <div className="relative mx-auto h-dvh max-h-[840px] w-full max-w-[420px]">
          {addressRoute.screen === 'notFound' ? <NotFoundPage /> : <Workspace addressRoute={addressRoute} />}
        </div>
      </div>
    </Provider>
  )
}