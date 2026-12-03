import { useEffect, useRef, useState, type FormEvent } from 'react'
import { applicationProcedures, procedureNames, won, type Procedure } from '@/application'
import { customerApiMessage, type ApiEvidence, type ApiFormVersion, type ApiIncident, type ApiIncidentDetail,
  type ApiOutcome, type ApiSupplement, type ApplicationType, type CustomerApi, type ReliefForm } from '@/customerApi'
import { applicationTypes, procedureFor } from '@/customerApplication'
import { useNavigation } from '@/navigation'
import { HistoryButton, HistoryFacts, HistoryLayout, HistoryLink, historyCard, historyCopy, historySecondary } from './HistoryLayout'
import { caseDate } from './caseHistory'

const statuses: Record<string, string> = {
  RECEIVED: '접수 완료', SUBMITTED: '접수 완료', IN_REVIEW: '심사 중',
  REVIEW: '심사 중', AWAITING_SUPPLEMENT: '보완 대기',
  SUPPLEMENT_REQUIRED: '보완 필요', SUPPLEMENT_PENDING: '보완 대기', FSS_SUBMITTED: '금융감독원 제출',
  REJECTED: '반려', WITHDRAWN: '철회', COMPLETED: '완료', CLOSED: '종료',
  REQUESTED: '검토 대기', SENT: '보완 요청', RESPONDED: '보완 제출 완료', APPROVED: '승인', PENDING: '처리 대기',
}
const evidenceNames: Record<string, string> = {
  ID_CARD: '신분증 사본', INCIDENT_CONFIRMATION: '사건사고사실확인원', RELIEF_APPLICATION: '피해구제신청서',
  PRIVACY_CONSENT: '개인정보 수집 동의서', TRANSFER_HISTORY: '이체 내역', EVIDENCE: '기타 증빙',
  PHOTO: '사진', CALL_RECORDING: '통화 녹음', TRANSCRIPT: '녹취록',
}
const additionalEvidenceTypes = ['EVIDENCE', 'TRANSFER_HISTORY', 'PHOTO', 'CALL_RECORDING', 'TRANSCRIPT']
const amendmentNames = { CORRECT: '신청 내용 정정', ADD_TRANSACTION: '피해 거래 추가', REPLACE: '첨부 파일 교체', WITHDRAW: '절차 철회' }
type CaseAction = { type: 'supplement'; request: ApiSupplement } | { type: 'amendment' }
const field = 'min-h-11 w-full rounded-xl border border-[#cfdfed] bg-white px-3 py-2 text-base focus:outline-2 focus:outline-[#126ac0]'
const statusLabel = (status: string) => statuses[status] ?? '처리 중'

function formInfo(version: ApiFormVersion): ReliefForm | undefined {
  try { return JSON.parse(version.formData) as ReliefForm } catch { return undefined }
}

export default function CustomerCasesScreen({ api, initialIncident, onResume, busy }: {
  api: CustomerApi
  initialIncident?: number
  onResume: (id: number, followUp?: Procedure) => Promise<boolean>
  busy?: boolean
}) {
  const { back } = useNavigation()
  const [incidents, setIncidents] = useState<ApiIncident[]>()
  const [detail, setDetail] = useState<ApiIncidentDetail>()
  const [evidences, setEvidences] = useState<ApiEvidence[]>([])
  const [outcomes, setOutcomes] = useState<ApiOutcome[]>([])
  const [selected, setSelected] = useState(initialIncident)
  const [action, setAction] = useState<CaseAction>()
  const [version, setVersion] = useState<ApiFormVersion>()
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [working, setWorking] = useState(false)
  const [revision, setRevision] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    setError('')
    setDetail(undefined)
    if (selected === undefined) {
      api.incidents(controller.signal).then((items) => {
        if (!controller.signal.aborted) setIncidents(items.filter(({ incidentStatus }) => incidentStatus !== 'DRAFT'))
      }).catch(handleError)
    } else {
      Promise.all([api.detail(selected, controller.signal), api.evidence(selected, controller.signal),
        api.results(selected, controller.signal)]).then(([data, files, results]) => {
        if (controller.signal.aborted) return
        if (data.incidentStatus === 'DRAFT') {
          setSelected(undefined)
          return
        }
        setDetail(data)
        setEvidences(files)
        setOutcomes(results)
      }).catch(handleError)
    }
    function handleError(error: unknown) {
      if (!controller.signal.aborted) setError(customerApiMessage(error))
    }
    return () => controller.abort()
  }, [api, selected, revision])

  const retry = () => setRevision((value) => value + 1)
  const backToList = () => {
    if (working || busy) return
    if (action) setAction(undefined)
    else if (version) setVersion(undefined)
    else if (selected !== undefined) {
      setSelected(undefined)
      setMessage('')
    } else back()
  }

  async function download(file: ApiEvidence) {
    if (!detail || working) return
    setWorking(true)
    setError('')
    try {
      const blob = await api.download(detail.incidentId, file.evidenceFileId)
      const url = URL.createObjectURL(blob)
      const anchor = document.createElement('a')
      anchor.href = url
      anchor.download = file.originalName ?? '제출 서류'
      anchor.click()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    } catch (error) {
      setError(customerApiMessage(error))
    } finally {
      setWorking(false)
    }
  }

  async function uploadEvidence(file: File, documentType: string) {
    if (!detail || working || busy) return
    setWorking(true)
    setMessage('')
    try {
      const uploaded = await api.upload(detail.incidentId, file, file.name, documentType, submittedTypes,
        { purpose: 'ADDITIONAL_EVIDENCE' })
      setEvidences((items) => [uploaded, ...items])
      setMessage('추가 증빙 서류를 첨부했어요.')
    } finally {
      setWorking(false)
    }
  }

  const submittedApplications = detail?.applications.filter(({ status }) => status !== 'DRAFT') ?? []
  const submittedProcedures = submittedApplications.flatMap(({ applicationType }) => procedureFor(applicationType) ?? [])
  const submittedTypes = [...new Set(submittedProcedures.map((procedure) => applicationTypes[procedure]))]
  const isOpen = detail && detail.incidentStatus !== 'CLOSED'
  const offered = isOpen ? applicationProcedures.filter((procedure) => !submittedProcedures.includes(procedure))
    : []
  const shownForm = version && formInfo(version)
  return <HistoryLayout title="신청내역 조회" onBack={backToList}
    heading={action ? (action.type === 'supplement' ? '보완 자료 제출' : '접수 후 변경 요청')
      : version ? (version.versionType === 'CONFIRMED' ? '확정 신청서' : '제출 신청서')
      : selected === undefined ? '신청 내역' : '신청 상세'}>
    {error && <div role="alert" className="space-y-2 text-sm">
      <p>{error}</p>
      <button className={historySecondary} onClick={retry}>다시 조회</button>
    </div>}
    {message && <p role="status" className="text-sm font-semibold text-[#0b60ad]">{message}</p>}
    {action && detail ? <CaseRequestForm api={api} detail={detail} evidence={evidences} action={action}
      onComplete={() => { setAction(undefined); setMessage('요청을 제출했어요.'); retry() }} />
      : version ? (shownForm ? <div className={historyCard}>
        <HistoryFacts rows={[
          ['신청인', shownForm.applicant?.name || '미등록'],
          ['생년월일', shownForm.applicant?.birthDate || '미등록'],
          ['주소', shownForm.applicant?.address || '미등록'],
          ['휴대폰번호', shownForm.applicant?.phone || '미등록'],
          ['집전화번호', shownForm.applicant?.telephone || '미등록'],
          ['이메일', shownForm.applicant?.email || '미등록'],
          ['신청 사유', shownForm.applicationReason || '미등록'],
          ['문서 버전', version.versionNo],
        ]} />
      </div> : <p>신청서 데이터를 읽을 수 없어요.</p>)
      : selected === undefined ? <>
        {!incidents && !error && <p role="status">신청 내역을 불러오고 있어요.</p>}
        {incidents?.length === 0 && <p>신청 내역이 없어요.</p>}
        {incidents?.map((item) => <HistoryLink key={item.incidentId} title={item.incidentNumber}
          detail={`${statusLabel(item.incidentStatus)} · ${caseDate(item.submittedAt ?? item.createdAt)}`}
          onClick={() => { setSelected(item.incidentId); setMessage('') }} />)}
      </> : detail ? <>
        <div className={historyCard}><HistoryFacts rows={[
          ['사건번호', detail.incidentNumber],
          ['사건 상태', statusLabel(detail.incidentStatus)],
          ['접수일', caseDate(detail.submittedAt)],
          ['피해 거래', `${detail.incidentTransactions.length}건`],
          ...submittedApplications.map((item) => {
            const procedure = procedureFor(item.applicationType)
            return [procedure ? procedureNames[procedure] : '신청 절차', statusLabel(item.status)] as const
          }),
        ]} /></div>
        {offered.map((procedure) => <HistoryButton key={procedure} disabled={busy || working}
          onClick={() => void onResume(detail.incidentId, procedure)}>{procedureNames[procedure]} 추가 신청</HistoryButton>)}
        {detail.supplementRequests.filter(({ status }) => status !== 'DRAFT').map((request) => (
          <section key={request.supplementRequestId} className={`${historyCard} space-y-3`}>
            <h3 className="font-bold">{statusLabel(request.status)}</h3>
            <HistoryFacts rows={[
              ['대상', [request.refundTarget && '환급', request.compensationTarget && '자율배상'].filter(Boolean).join(' · ')],
              ['제출 기한', caseDate(request.dueAt)],
              ['요청 내용', request.message],
              ['필요 자료', request.requiredItems],
            ]} />
            {request.status === 'SENT' && <HistoryButton disabled={working} onClick={() => setAction({ type: 'supplement', request })}>보완하기</HistoryButton>}
          </section>
        ))}
        {detail.applicationFormVersions.filter((item) => ['CONFIRMED', 'SUBMITTED'].includes(item.versionType)).map((item) =>
          <HistoryLink key={item.formVersionId} title={item.versionType === 'CONFIRMED' ? '확정 신청서' : '제출 신청서'}
            detail={`버전 ${item.versionNo}`} onClick={() => setVersion(item)} />)}
        {isOpen && detail.submittedAt && <CaseEvidenceUpload busy={Boolean(busy || working)} onUpload={uploadEvidence} />}
        {evidences.map((file) => <HistoryLink key={file.evidenceFileId}
          title={evidenceNames[file.documentType] ?? '제출 자료'} detail={file.originalName}
          action="다운로드" onClick={() => void download(file)} />)}
        {detail.refundResults.map((result) => <div key={result.refundResultId} className={historyCard}>
          <HistoryFacts rows={[
            ['환급 결과 통지', caseDate(result.noticeDate)],
            ['환급 결과 금액', won(Number(result.refundAmount))],
            ['관련 계좌', result.maskedAccountNumber],
          ]} />
        </div>)}
        {outcomes.map((result) => <section key={result.applicationId} className={`${historyCard} space-y-2`}>
          <h3 className="font-bold">{result.applicationType === 'COMPENSATION' ? '자율배상 결과' : '환급 절차 결과'}</h3>
          <HistoryFacts rows={[
            ['결과', statusLabel(result.status)],
            ...(result.amount !== null ? [['모의 배상액', won(Number(result.amount))] as const] : []),
            ...(result.message ? [['안내', result.message] as const] : []),
          ]} />
        </section>)}
        {isOpen && <button className={historySecondary} disabled={working}
          onClick={() => setAction({ type: 'amendment' })}>접수 후 변경 요청</button>}
        {detail.amendmentRequests.map((request) => <div key={request.amendmentRequestId} className={historyCard}>
          <HistoryFacts rows={[
            ['변경 요청', amendmentNames[request.requestType as keyof typeof amendmentNames] ?? '변경 요청'],
            ['상태', statusLabel(request.status)],
            ['사유', request.reason],
          ]} />
        </div>)}
      </> : !error && <p role="status">신청 정보를 불러오고 있어요.</p>}
  </HistoryLayout>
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
        {additionalEvidenceTypes.map((type) => <option key={type} value={type}>{evidenceNames[type]}</option>)}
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
