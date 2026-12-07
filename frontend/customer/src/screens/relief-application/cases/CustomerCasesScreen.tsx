import { isAxiosError } from 'axios'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { procedureNames, recentSubmissions, won, type Procedure } from '@/application'
import { customerApiMessage, type ApiEvidence, type ApiFormVersion, type ApiIncident, type ApiIncidentDetail,
  type ApiOutcome, type ApiSupplement, type ApplicationType, type CustomerApi } from '@/customerApi'
import { applicationTypes, procedureFor } from '@/customerApplication'
import { useNavigation } from '@/navigation'
import { NotFoundPage } from '@/screens/NotFoundPage'
import { CaseDetailScreen } from './CaseDetailScreen'
import { CustomerCaseForm, CustomerCaseMaterials, CustomerEvidenceScreen, SubmittedCompensationPdf, isApplicationPdf, isCompensationPdf } from './CustomerCaseDocuments'
import { CaseFacts, HistoryButton, HistoryFacts, HistoryLayout, HistoryLink, HistoryNotice, historyCard, historyCopy, historySecondary } from './HistoryLayout'
import { SubmissionHistoryScreen } from './SubmissionHistoryScreen'
import { caseDate, type ReliefCase } from './caseHistory'
import { caseProgress, evidenceTitle, historyRecord, isAwaitingEmployeeReview, procedureStatusLabel, statusLabel, supplementTargets } from './customerCaseHistory'

const additionalEvidenceTypes = ['EVIDENCE', 'TRANSFER_HISTORY', 'PHOTO', 'CALL_RECORDING', 'TRANSCRIPT']
const amendmentNames = { CORRECT: '신청 내용 정정', ADD_TRANSACTION: '피해 거래 추가', REPLACE: '첨부 파일 교체', WITHDRAW: '절차 철회' }
type CaseAction = { type: 'supplement'; request: ApiSupplement } | { type: 'amendment' }
type CaseView = { page: 'materials' | 'requests' }
  | { page: 'request' | 'submittedSupplement'; request: ApiSupplement }
  | { page: 'action'; action: CaseAction }
  | { page: 'result'; procedure: Procedure }
  | { page: 'evidence'; file: ApiEvidence }
  | { page: 'form'; form: ApiFormVersion }

const field = 'min-h-11 w-full rounded-xl border border-[#cfdfed] bg-white px-3 py-2 text-base focus:outline-2 focus:outline-[#126ac0]'
const emptyActivities = {}

export default function CustomerCasesScreen({ api, initialIncident, onResume, busy }: {
  api: CustomerApi
  initialIncident?: number
  onResume: (id: number, followUp?: Procedure) => Promise<boolean>
  busy?: boolean
}) {
  const { back: exitHistory } = useNavigation()
  const [incidents, setIncidents] = useState<ApiIncident[]>()
  const [listError, setListError] = useState('')
  const [selected, setSelected] = useState(initialIncident)
  const [loaded, setLoaded] = useState<{ detail: ApiIncidentDetail; files: ApiEvidence[]; results: ApiOutcome[] }>()
  const [path, setPath] = useState<CaseView[]>([])
  const [error, setError] = useState('')
  const [missingIncident, setMissingIncident] = useState<number>()
  const [message, setMessage] = useState('')
  const [working, setWorking] = useState(false)
  const [revision, setRevision] = useState(0)
  const listFocus = useRef<HTMLElement | null>(null)
  const selectedCase = selected === loaded?.detail.incidentId ? loaded : undefined
  const view = path.at(-1)
  const waitingIncident = !view && selected !== missingIncident && selectedCase && isAwaitingEmployeeReview(selectedCase.detail.incidentStatus)
    ? selectedCase.detail.incidentId : undefined

  useEffect(() => {
    const controller = new AbortController()
    setListError('')
    void api.incidents(controller.signal).then((items) => {
      if (!controller.signal.aborted) setIncidents(items)
    }).catch((problem: unknown) => {
      if (!controller.signal.aborted) setListError(customerApiMessage(problem))
    })
    return () => controller.abort()
  }, [api, revision])

  useEffect(() => {
    if (selected === undefined) return
    const controller = new AbortController()
    setLoaded(undefined)
    setError('')
    setMissingIncident(undefined)
    const attachmentsAndResults = Promise.allSettled([
      api.evidence(selected, controller.signal), api.results(selected, controller.signal),
    ])
    void api.detail(selected, controller.signal).then(async (detail) => {
      if (controller.signal.aborted) return
      if (detail.incidentStatus === 'DRAFT') {
        setPath([])
        setSelected(undefined)
        return
      }
      const [files, results] = await attachmentsAndResults
      if (controller.signal.aborted) return
      setLoaded({
        detail,
        files: files.status === 'fulfilled' ? files.value : [],
        results: results.status === 'fulfilled' ? results.value : [],
      })
      if (files.status === 'rejected' || results.status === 'rejected') {
        setError('일부 서류나 결과를 불러오지 못했어요.')
      }
    }).catch((problem: unknown) => {
      if (controller.signal.aborted) return
      if (isAxiosError(problem) && problem.response?.status === 404) {
        setMissingIncident(selected)
        controller.abort()
      } else {
        setError(customerApiMessage(problem))
      }
    })
    return () => controller.abort()
  }, [api, selected, revision])

  useEffect(() => {
    if (selected === undefined) listFocus.current?.focus({ preventScroll: true })
  }, [selected])

  useEffect(() => {
    if (waitingIncident === undefined) return
    const controller = new AbortController()
    let checking = false

    async function checkReviewStart(incidentId: number) {
      if (checking || document.hidden || controller.signal.aborted) return
      checking = true
      try {
        const detail = await api.detail(incidentId, controller.signal)
        if (!controller.signal.aborted && !isAwaitingEmployeeReview(detail.incidentStatus)) {
          setRevision((value) => value + 1)
        }
      } catch (problem: unknown) {
        if (!controller.signal.aborted && isAxiosError(problem) && problem.response?.status === 404) {
          setMissingIncident(incidentId)
        }
      } finally {
        checking = false
      }
    }

    const check = () => void checkReviewStart(waitingIncident)
    const timer = window.setInterval(check, 10_000)
    window.addEventListener('focus', check)
    return () => {
      controller.abort()
      window.clearInterval(timer)
      window.removeEventListener('focus', check)
    }
  }, [api, waitingIncident, revision])

  function retry() {
    setRevision((value) => value + 1)
  }

  function open(item: ReliefCase) {
    const target = incidents?.find(({ incidentNumber }) => incidentNumber === item.id)
    if (!target) return
    listFocus.current = document.activeElement instanceof HTMLElement ? document.activeElement : null
    setPath([])
    setMessage('')
    setSelected(target.incidentId)
  }

  function push(next: CaseView) {
    setPath((previous) => [...previous, next])
  }

  function back() {
    if (working || busy) return
    if (view) setPath((previous) => previous.slice(0, -1))
    else setSelected(undefined)
  }

  function completeRequest() {
    setPath([])
    setMessage('요청을 제출했어요.')
    retry()
  }

  async function download(detail: ApiIncidentDetail, file: ApiEvidence) {
    if (working) return
    setWorking(true)
    setError('')
    try {
      const blob = await api.download(detail.incidentId, file.evidenceFileId)
      const url = URL.createObjectURL(blob)
      const anchor = document.createElement('a')
      anchor.href = url
      anchor.download = file.originalName ?? evidenceTitle(file)
      anchor.click()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    } catch (problem) {
      setError(customerApiMessage(problem))
    } finally {
      setWorking(false)
    }
  }

  async function uploadAdditionalEvidence(detail: ApiIncidentDetail, file: File, documentType: string) {
    if (working || busy) return
    const types = detail.applications.filter(({ status }) => status !== 'DRAFT')
      .flatMap(({ applicationType }) => procedureFor(applicationType) ?? [])
      .map((procedure) => applicationTypes[procedure])
    setWorking(true)
    setMessage('')
    try {
      const uploaded = await api.upload(detail.incidentId, file, file.name, documentType, types, { purpose: 'ADDITIONAL_EVIDENCE' })
      setLoaded((previous) => previous?.detail.incidentId === detail.incidentId
        ? { ...previous, files: [uploaded, ...previous.files] } : previous)
      setMessage('추가 증빙 서류를 첨부했어요.')
    } finally {
      setWorking(false)
    }
  }

  const feedback = <>
    {error && <div role="alert" className="space-y-2 text-sm">
      <p>{error}</p>
      <button type="button" className={historySecondary} onClick={retry}>다시 조회</button>
    </div>}
    {message && <p role="status" className="text-sm font-semibold text-[#0b60ad]">{message}</p>}
  </>

  function renderCase() {
    if (!selectedCase) return (
      <HistoryLayout title="신청 진행 현황" heading="신청 진행 현황" onBack={back}>
        {feedback}
        {!error && <p role="status">신청 정보를 불러오고 있어요.</p>}
      </HistoryLayout>
    )
    const { detail, files, results } = selectedCase
    const requests = detail.supplementRequests.filter(({ status }) => status !== 'DRAFT')
    const activeRequest = requests.find(({ status }) => status === 'SENT')
    const submittedRequest = requests.find(({ status }) => status === 'RESPONDED')
    const item = caseProgress(detail, activeRequest ?? submittedRequest)
    const showMaterials = () => push({ page: 'materials' })
    const showRequests = () => push({ page: 'requests' })
    const showEvidence = (file: ApiEvidence) => push({ page: 'evidence', file })
    const showForm = (form: ApiFormVersion) => push({ page: 'form', form })
    const showRequest = (request: ApiSupplement) => push({
      page: request.status === 'RESPONDED' ? 'submittedSupplement' : 'request', request,
    })
    const showSupplement = (request: ApiSupplement) => push({ page: 'action', action: { type: 'supplement', request } })

    switch (view?.page) {
      case 'materials':
        return <CustomerCaseMaterials item={item} detail={detail} files={files} onBack={back} onFile={showEvidence}
          onForm={showForm} onRequests={showRequests}
          upload={detail.submittedAt && detail.incidentStatus !== 'CLOSED' ? <CaseEvidenceUpload busy={Boolean(busy || working)}
            onUpload={(file, documentType) => uploadAdditionalEvidence(detail, file, documentType)} /> : undefined}
          feedback={feedback} />
      case 'evidence':
        return <CustomerEvidenceScreen key={view.file.evidenceFileId} api={api} incidentId={detail.incidentId} file={view.file} onBack={back} />
      case 'form':
        return <CustomerCaseForm detail={detail} form={view.form} onBack={back} />
      case 'requests':
        return <CustomerSupplementHistory item={item} requests={requests} onBack={back} onOpen={showRequest} />
      case 'request':
      case 'submittedSupplement':
        return <CustomerSupplementDetails item={item} request={view.request} onBack={back}
          onApply={() => showSupplement(view.request)} onHistory={showRequests} onMaterials={showMaterials} />
      case 'action':
        return (
          <HistoryLayout title={view.action.type === 'supplement' ? '보완 서류 제출' : '접수 후 변경 요청'}
            heading={view.action.type === 'supplement' ? '요청받은 서류를 첨부해 주세요' : '접수 후 변경 요청'}
            description={view.action.type === 'supplement' ? '제출 전에 파일을 확인해 주세요.' : undefined} onBack={back}>
            {view.action.type === 'supplement' && <div className={historyCard}><HistoryFacts rows={[
              ['대상 절차', supplementTargets(view.action.request).map((procedure) => procedureNames[procedure]).join(' · ') || '미기록'],
              ['제출 기한', caseDate(view.action.request.dueAt)],
              ['요청된 서류', view.action.request.requiredItems || '미기록'],
            ]} /></div>}
            <CaseRequestForm key={view.action.type === 'supplement' ? view.action.request.supplementRequestId : 'amend'}
              api={api} detail={detail} evidence={files} action={view.action} onComplete={completeRequest} />
          </HistoryLayout>
        )
      case 'result':
        return <CustomerOutcome item={item} detail={detail} procedure={view.procedure} results={results} onBack={back}
          onMaterials={showMaterials} onForm={showForm} />
      default: {
        const outcomeProcedures = results.flatMap(({ applicationType }) => procedureFor(applicationType) ?? [])
        const refundStatus = item.procedureStatuses?.refund
        if (detail.refundResults.length && refundStatus && refundStatus !== 'REJECTED' && refundStatus !== 'WITHDRAWN'
          && !outcomeProcedures.includes('refund')) outcomeProcedures.push('refund')
        const pending = detail.applications.filter(({ status }) => status === 'DRAFT')
        const pendingProcedure = pending.length === 1 ? procedureFor(pending[0].applicationType) : undefined
        return (
          <CaseDetailScreen item={item}
            onBack={back} onExit={exitHistory}
            onRequest={() => activeRequest && showRequest(activeRequest)}
            onSupplement={() => activeRequest && showSupplement(activeRequest)}
            onSubmittedSupplement={() => submittedRequest && showRequest(submittedRequest)}
            onMaterials={showMaterials} onResult={(procedure) => push({ page: 'result', procedure })}
            onAdditional={() => item.offer && void onResume(detail.incidentId, item.offer)}
            onContinue={pending.length ? () => void onResume(detail.incidentId) : undefined}
            server={{
              results: outcomeProcedures,
              supplementSubmitted: Boolean(submittedRequest && item.request === 'review'),
              continueLabel: pendingProcedure ? `${procedureNames[pendingProcedure]} 이어서 준비하기` : '작성 이어가기',
              documents: <>
                {files.filter((file) => isApplicationPdf(file) && !isCompensationPdf(file) && file.mimeType === 'application/pdf').map((file) => (
                  <section key={file.evidenceFileId} aria-label={`${evidenceTitle(file)} PDF`} className={`${historyCard} space-y-2`}>
                    <h3 className="text-sm font-bold text-[#203b57]">{evidenceTitle(file)} PDF</h3>
                    {file.documentType === 'RELIEF_APPLICATION' && file.originalName && <p className={historyCopy}>{file.originalName}</p>}
                    <div className="grid grid-cols-2 gap-2">
                      <button type="button" className={historySecondary} onClick={() => showEvidence(file)}>PDF 읽기</button>
                      <button type="button" className={historySecondary} disabled={working} onClick={() => void download(detail, file)}>PDF 다운로드</button>
                    </div>
                  </section>
                ))}
                <SubmittedCompensationPdf key={detail.incidentId} api={api} detail={detail} file={files.find(isCompensationPdf)} />
              </>,
            }}
            supplementSection={<>
              {feedback}
              {Boolean(requests.length) && (
                <HistoryLink title="보완 요청 및 제출 이력" detail="이전 요청과 제출 상태" onClick={showRequests} />
              )}
              {detail.incidentStatus !== 'CLOSED' && (
                <button type="button" className={historySecondary}
                  onClick={() => push({ page: 'action', action: { type: 'amendment' } })}>접수 후 변경 요청</button>
              )}
              {detail.amendmentRequests.map((request) => (
                <div key={request.amendmentRequestId} className={historyCard}>
                  <HistoryFacts rows={[
                    ['변경 요청', amendmentNames[request.requestType as keyof typeof amendmentNames] ?? '변경 요청'],
                    ['상태', statusLabel(request.status)],
                    ['사유', request.reason],
                  ]} />
                </div>
              ))}
            </>} />
        )
      }
    }
  }

  if (selected !== undefined && missingIncident === selected) return <NotFoundPage />

  const records = (incidents ?? []).filter(({ incidentStatus }) => incidentStatus !== 'DRAFT').map(historyRecord)
  const recent = new Set(recentSubmissions(records.map(({ id, submittedAt }) => ({ receiptNumber: id, submittedAt })))
    .map(({ receiptNumber }) => receiptNumber))
  return <>
    <div className="h-full" hidden={selected !== undefined}>
      <SubmissionHistoryScreen records={records.filter(({ id }) => recent.has(id))} activities={emptyActivities}
        onOpen={open} onBack={exitHistory} server={{
          loading: incidents === undefined && !listError, error: listError || undefined, retry,
        }} />
    </div>
    {selected !== undefined && renderCase()}
  </>
}

function CustomerSupplementDetails({ item, request, onBack, onApply, onHistory, onMaterials }: {
  item: ReliefCase; request: ApiSupplement; onBack: () => void; onApply: () => void; onHistory: () => void; onMaterials: () => void
}) {
  const open = request.status === 'SENT'
  const submitted = request.status === 'RESPONDED'
  return (
    <HistoryLayout title={submitted ? '보완 서류 제출 내역' : '보완 요청'}
      heading={open ? '추가 서류를 제출해 주세요' : submitted ? '보완 서류가 제출되었어요' : statusLabel(request.status)}
      onBack={onBack} footer={<HistoryButton onClick={open ? onApply : onBack}>{open ? '보완 서류 제출하기' : '확인'}</HistoryButton>}>
      <CaseFacts item={item} />
      <HistoryNotice title={open ? '제출 기한을 확인해 주세요' : '요청 정보'} tone={open ? 'warning' : 'info'}>
        <HistoryFacts rows={[
          ['대상 절차', supplementTargets(request).map((procedure) => procedureNames[procedure]).join(' · ') || '미기록'],
          ['요청일', caseDate(request.sentAt ?? request.createdAt)],
          ['제출 기한', caseDate(request.dueAt)],
          ['상태', statusLabel(request.status)],
        ]} />
      </HistoryNotice>
      <section className={`${historyCard} space-y-2`}>
        <h3 className="font-bold">요청된 서류</h3>
        <p className={historyCopy}>{request.requiredItems || '요청된 서류 정보가 없어요.'}</p>
        <h4 className="text-sm font-semibold">요청 사유</h4>
        <p className={historyCopy}>{request.message || '요청 사유가 기록되지 않았어요.'}</p>
      </section>
      {submitted && <HistoryLink title="제출한 신청서 및 서류" onClick={onMaterials} />}
      <HistoryLink title="보완 요청 및 제출 이력" detail="이전 요청과 제출 자료" onClick={onHistory} />
    </HistoryLayout>
  )
}

function CustomerSupplementHistory({ item, requests, onBack, onOpen }: {
  item: ReliefCase; requests: ApiSupplement[]; onBack: () => void; onOpen: (request: ApiSupplement) => void
}) {
  return (
    <HistoryLayout title="보완 요청 및 제출 이력" heading="보완 요청 및 제출 이력"
      onBack={onBack} footer={<HistoryButton onClick={onBack}>확인</HistoryButton>}>
      <CaseFacts item={item} />
      {requests.map((request) => (
        <HistoryLink key={request.supplementRequestId} title={request.requiredItems || '보완 요청'}
          detail={`${caseDate(request.sentAt ?? request.createdAt)} · ${statusLabel(request.status)}`}
          onClick={() => onOpen(request)} />
      ))}
    </HistoryLayout>
  )
}

function CustomerOutcome({ item, detail, procedure, results, onBack, onMaterials, onForm }: {
  item: ReliefCase; detail: ApiIncidentDetail; procedure: Procedure; results: ApiOutcome[]
  onBack: () => void; onMaterials: () => void; onForm: (form: ApiFormVersion) => void
}) {
  const refund = procedure === 'refund'
  const outcome = results.find(({ applicationType }) => procedureFor(applicationType) === procedure)
  const confirmed = detail.applicationFormVersions.find(({ formVersionId }) => formVersionId === detail.confirmedFormVersionId)
  const title = refund ? '환급금 내역' : '자율배상 결과'
  const status = item.procedureStatuses?.[procedure]
  const refundRecords = refund && status !== 'REJECTED' && status !== 'WITHDRAWN' ? detail.refundResults : []
  return (
    <HistoryLayout title={title}
      heading={status ? procedureStatusLabel(status) : title}
      onBack={onBack} footer={<HistoryButton onClick={onBack}>신청 진행 현황 보기</HistoryButton>}>
      {outcome && <div className={historyCard}><HistoryFacts rows={[
        ['처리 상태', status ? procedureStatusLabel(status) : statusLabel(outcome.status)],
        ...(outcome.amount !== null && !refundRecords.length
          ? [['결정 금액', won(Number(outcome.amount))] as const] : []),
      ]} /></div>}
      {refundRecords.map((record) => (
        <section key={record.refundResultId} className={`${historyCard} space-y-2`} aria-label="결과 요약">
          <p className={historyCopy}>확정 피해환급금</p>
          <p className="text-[29px] font-extrabold">{won(Number(record.refundAmount))}</p>
          <HistoryFacts rows={[['결정 통지일', caseDate(record.noticeDate)], ['관련 계좌', record.maskedAccountNumber]]} />
        </section>
      ))}
      {outcome?.message && <HistoryNotice title="은행이 안내한 처리 사유">{outcome.message}</HistoryNotice>}
      <CaseFacts item={item} />
      {confirmed && <HistoryLink title="확정 신청서" detail="은행이 확정한 신청서" onClick={() => onForm(confirmed)} />}
      <HistoryLink title="제출한 신청서 및 서류" detail="신청서와 증빙 자료 확인" onClick={onMaterials} />
    </HistoryLayout>
  )
}


function CaseEvidenceUpload({ busy, onUpload }: {
  busy: boolean; onUpload: (file: File, documentType: string) => Promise<void>
}) {
  const [file, setFile] = useState<File>()
  const [error, setError] = useState('')

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!file || busy) return
    const form = event.currentTarget
    const documentType = String(new FormData(form).get('documentType'))
    setError('')
    try {
      await onUpload(file, documentType)
      form.reset()
      setFile(undefined)
    } catch (error) {
      setError(customerApiMessage(error))
    }
  }

  return <form onSubmit={submit} aria-label="추가 증빙 서류 첨부" className={`${historyCard} space-y-3`}>
    <h3 className="font-bold">추가 증빙 서류 첨부</h3>
    <p className={historyCopy}>접수한 신청에 추가로 제출할 증빙 서류를 첨부해 주세요.</p>
    <label className="block space-y-1 text-sm font-semibold">서류 종류
      <select name="documentType" className={field} disabled={busy}>
        {additionalEvidenceTypes.map((type) => <option key={type} value={type}>{evidenceTitle({ documentType: type, originalName: null })}</option>)}
      </select>
    </label>
    <label className="block space-y-1 text-sm font-semibold">추가 증빙 파일
      <input name="file" type="file" className={field} accept=".jpg,.jpeg,.png,.pdf,.mp3,.wav,.m4a,.txt,.doc,.docx,.hwp,.hwpx"
        required disabled={busy} onChange={(event) => {
          setError('')
          setFile(event.target.files?.[0])
        }} />
    </label>
    {error && <p role="alert" className="text-sm text-[#a23a19]">{error}</p>}
    <button type="submit" className={historySecondary} disabled={!file || busy}>첨부하기</button>
  </form>
}

function CaseRequestForm({ api, detail, evidence, action, onComplete }: {
  api: CustomerApi; detail: ApiIncidentDetail; evidence: ApiEvidence[]; action: CaseAction; onComplete: () => void
}) {
  const [working, setWorking] = useState(false)
  const [error, setError] = useState('')
  const [kind, setKind] = useState<keyof typeof amendmentNames>('CORRECT')
  const [transactions, setTransactions] = useState<Awaited<ReturnType<CustomerApi['transactions']>>>()
  const key = useRef(crypto.randomUUID())
  const uploaded = useRef<{ file: File; id: number } | undefined>(undefined)
  const applications = detail.applications.filter((item) => item.status !== 'DRAFT')
  const supplement = action.type === 'supplement' ? action.request : undefined
  useEffect(() => {
    if (supplement || kind !== 'ADD_TRANSACTION') return
    const controller = new AbortController()
    setError('')
    api.transactions(detail.incidentId, controller.signal).then(setTransactions).catch((error: unknown) => {
      if (!controller.signal.aborted) setError(customerApiMessage(error))
    })
    return () => controller.abort()
  }, [api, detail.incidentId, kind, supplement])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (working) return
    const data = new FormData(event.currentTarget)
    const reason = String(data.get('reason') ?? '').trim()
    const corrected = String(data.get('correction') ?? '').trim()
    const file = data.get('file')
    const application = applications.find(({ applicationId }) => applicationId === Number(data.get('applicationId')))
    const evidenceId = Number(data.get('evidenceId'))
    const transactionIds = data.getAll('transactionIds').map(Number)
    setWorking(true)
    setError('')
    try {
      if (supplement && !reason && !corrected && !(file instanceof File && file.size)) {
        throw new Error('보완 내용이나 첨부파일을 입력해 주세요.')
      }
      if (!supplement && (!application || !reason)) throw new Error('신청 절차와 사유를 입력해 주세요.')
      if (!supplement && kind === 'CORRECT' && !corrected) throw new Error('정정할 내용을 입력해 주세요.')
      if (!supplement && kind === 'ADD_TRANSACTION' && !transactionIds.length) throw new Error('추가할 거래를 선택해 주세요.')
      if (!supplement && kind === 'REPLACE' && (!evidenceId || !(file instanceof File && file.size))) {
        throw new Error('기존 서류와 교체할 파일을 선택해 주세요.')
      }
      const ids: number[] = []
      if (file instanceof File && file.size) {
        if (uploaded.current?.file !== file) {
          const previous = evidence.find((item) => item.evidenceFileId === evidenceId)
          const type = application && procedureFor(application.applicationType)
          const types: ApplicationType[] = type ? [applicationTypes[type]] : []
          const result = await api.upload(detail.incidentId, file, file.name, previous?.documentType ?? 'EVIDENCE', types,
            supplement ? { supplementRequestId: supplement.supplementRequestId } : { purpose: 'AMENDMENT' })
          if (!result.evidenceVersionId) throw new Error('업로드한 서류 번호를 확인할 수 없어요.')
          uploaded.current = { file, id: result.evidenceVersionId }
        }
        ids.push(uploaded.current.id)
      }
      if (supplement) {
        const targets = applications.filter((item) => (procedureFor(item.applicationType) === 'refund' && supplement.refundTarget)
          || (procedureFor(item.applicationType) === 'compensation' && supplement.compensationTarget))
        await api.respond(supplement.supplementRequestId, {
          version: detail.version, message: reason, evidenceVersionIds: ids,
          applicationUpdates: corrected ? targets.map(({ applicationId }) => ({
            applicationId, compensationForm: { applicationReason: corrected },
          })) : [],
        }, key.current)
      } else if (application) {
        await api.amend(detail.incidentId, {
          version: detail.version, amendmentType: kind, applicationIds: [application.applicationId], reason,
          evidenceVersionIds: ids, changes: {
            ...(corrected ? { applicationReason: corrected } : {}),
            ...(transactionIds.length ? { transactionIds } : {}),
            ...(evidenceId ? { evidenceFileId: evidenceId } : {}),
          },
        }, key.current)
      }
      onComplete()
    } catch (error) {
      setError(customerApiMessage(error))
    } finally {
      setWorking(false)
    }
  }

  return <form onSubmit={submit} className={`${historyCard} space-y-4`}>
    {!supplement && <>
      <label className="block space-y-1 text-sm font-semibold">신청 절차
        <select name="applicationId" className={field}>{applications.map((item) => {
          const procedure = procedureFor(item.applicationType)
          return <option key={item.applicationId} value={item.applicationId}>{procedure ? procedureNames[procedure] : '신청 절차'}</option>
        })}</select>
      </label>
      <label className="block space-y-1 text-sm font-semibold">변경 유형
        <select className={field} value={kind} onChange={(event) => setKind(event.target.value as typeof kind)}>
          {Object.entries(amendmentNames).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
        </select>
      </label>
    </>}
    <label className="block space-y-1 text-sm font-semibold">{supplement ? '보완 설명' : '요청 사유'}
      <textarea className={field} name="reason" rows={3} maxLength={2000} required={!supplement} />
    </label>
    {(supplement || kind === 'CORRECT') && <label className="block space-y-1 text-sm font-semibold">수정할 신청 사유
      <textarea className={field} name="correction" rows={3} maxLength={2000} required={!supplement} />
    </label>}
    {!supplement && kind === 'ADD_TRANSACTION' && <fieldset className="space-y-2">
      <legend className="text-sm font-semibold">추가할 거래</legend>
      {transactions?.filter(({ selectable, transactionId }) => selectable
        && !detail.incidentTransactions.some((item) => item.transactionId === transactionId)).map((item) => (
        <label key={item.transactionId} className="flex items-center gap-2 text-sm">
          <input type="checkbox" name="transactionIds" value={item.transactionId} />
          {caseDate(item.transactedAt, true)} · {won(Number(item.amount))}
        </label>
      ))}
    </fieldset>}
    {(supplement || kind === 'REPLACE') && <>
      {!supplement && <label className="block space-y-1 text-sm font-semibold">교체할 서류
        <select required name="evidenceId" className={field}>
          <option value="">서류 선택</option>
          {evidence.map((item) => <option key={item.evidenceFileId} value={item.evidenceFileId}>{item.originalName}</option>)}
        </select>
      </label>}
      <label className="block space-y-1 text-sm font-semibold">첨부파일
        <input className={field} name="file" type="file" accept=".jpg,.jpeg,.png,.pdf,.mp3,.wav,.m4a" required={!supplement} />
      </label>
    </>}
    {error && <p role="alert" className="text-sm text-[#a23a19]">{error}</p>}
    <button type="submit" disabled={working} className={historySecondary}>{working ? '제출하고 있어요' : '제출'}</button>
  </form>
}
