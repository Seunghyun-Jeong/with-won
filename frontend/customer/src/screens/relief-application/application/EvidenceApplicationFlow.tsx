import { useEffect, useMemo, useRef, useState } from 'react'
import { won, type Draft, type SaveApplicationDraft } from '@/application'
import { customerApiMessage, type ApiEvidence, type CustomerApi } from '@/customerApi'
import { applicationTypes } from '@/customerApplication'
import { useNavigation } from '@/navigation'
import { CustomerEvidenceScreen } from '../cases/CustomerEvidenceScreen'
import { compensationDateIssue } from './applicationDates'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'
import { secondaryButton } from './DocumentAttachments'
import { DocumentFormSection, FieldInput } from './DocumentForm'
import { ReviewedPdfActions } from './ReviewedPdfActions'
import { EvidenceIncidentReview } from './EvidenceIncidentReview'
import { evidenceApplicationSteps, evidenceDetailsStep, evidenceNarrative, evidencePacket, evidenceQuestionnaireComplete,
  evidenceQuestionnaireStep, evidenceRefundAccount, evidenceReviewStep, evidenceUploadStep, isGeneratedApplication,
  matchEvidenceTransactions, type EvidenceQuestionnaire } from './evidenceApplication'
import { questionnaireAnswers, questionnaireNotes, questionnaireQuestions, unauthorizedTransferDeclaration,
  type ReviewedPdfs, type TestPackage, type TestPackages } from './submissionDocuments'

const groups = [
  { type: 'RELIEF_APPLICATION', label: '피해구제신청서', formats: 'PDF, JPG, PNG', accept: '.pdf,.jpg,.jpeg,.png', required: true },
  { type: 'INCIDENT_CONFIRMATION', label: '사건사고사실확인원', formats: 'PDF, JPG, PNG', accept: '.pdf,.jpg,.jpeg,.png', required: true },
  { type: 'ID_CARD', label: '신분증 사본', formats: 'PDF, JPG, PNG', accept: '.pdf,.jpg,.jpeg,.png', required: true },
  { type: 'TRANSFER_HISTORY', label: '이체내역 캡처', formats: 'PDF, JPG, PNG', accept: '.pdf,.jpg,.jpeg,.png' },
  { type: 'PHOTO', label: '문자·메신저 캡처', formats: 'JPG, PNG', accept: '.jpg,.jpeg,.png' },
  { type: 'CALL_RECORDING', label: '통화 녹음', formats: 'M4A, MP3, WAV', accept: '.m4a,.mp3,.wav' },
  { type: 'TRANSCRIPT', label: '카카오톡 대화 내보내기', formats: 'TXT', accept: '.txt' },
] as const
const card = 'space-y-3 rounded-2xl border border-[#e0e8ef] bg-white p-4'
const copy = 'text-sm leading-relaxed break-keep text-[#545d65]'
const mimeTypes: Record<string, string> = {
  pdf: 'application/pdf', jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png',
  m4a: 'audio/mp4', mp3: 'audio/mpeg', wav: 'audio/wav', txt: 'text/plain',
}
const emptyAnswers: EvidenceQuestionnaire = {}
type Review = { packet: TestPackage; pdf: Blob }

export function EvidenceApplicationFlow({ draft, api, update, save, onSubmit, consent, busy }: {
  draft: Draft
  api: CustomerApi
  update: (value: Partial<Draft>) => void
  save: SaveApplicationDraft
  onSubmit: (packages: TestPackages, transactionCount: number, total: number, pdfs?: ReviewedPdfs) => void
  consent?: string
  busy?: boolean
}) {
  const { setModal } = useNavigation()
  const incidentId = draft.remote!.incidentId
  const [files, setFiles] = useState<ApiEvidence[]>()
  const [review, setReview] = useState<Review>()
  const [pdfError, setPdfError] = useState('')
  const [pdfRetry, setPdfRetry] = useState(0)
  const [previewFile, setPreviewFile] = useState<ApiEvidence>()
  const [working, setWorking] = useState('')
  const [error, setError] = useState('')
  const [reload, setReload] = useState(0)
  const action = useRef(false)
  const disabled = Boolean(working || busy)
  const source = draft.extractedApplication
  const answers = draft.evidenceQuestionnaire ?? emptyAnswers
  const requestsCompensation = draft.procedures.includes('compensation')
  const requestsRefund = draft.procedures.includes('refund')
  const steps = evidenceApplicationSteps(draft.procedures)
  const questionnaireReady = evidenceQuestionnaireComplete(answers)
  const stage = !source ? evidenceUploadStep : requestsCompensation && draft.step === evidenceReviewStep && !questionnaireReady
    ? evidenceQuestionnaireStep : draft.step
  const reviewing = stage === evidenceReviewStep
  const answering = stage === evidenceQuestionnaireStep
  const confirming = stage === evidenceDetailsStep
  const rows = useMemo(() => matchEvidenceTransactions(draft), [draft])
  const compensationTransfers = useMemo(() => rows.filter(({ compensation }) => compensation).map(({ transfer }) => transfer), [rows])
  const packet = useMemo(() => reviewing && requestsCompensation && questionnaireReady && answers.unauthorizedTransferConfirmed === true
    && compensationTransfers.length && source && consent ? evidencePacket({ ...source, compensationTransfers }, answers, consent) : undefined,
  [reviewing, requestsCompensation, questionnaireReady, answers, compensationTransfers, source, consent])
  const prepared = packet && review?.packet === packet ? review : undefined

  useEffect(() => {
    if (!packet) return
    let active = true
    setPdfError('')
    void import('./applicationPdf').then(({ createApplicationPdf }) => createApplicationPdf('compensation', packet, true))
      .then((pdf) => { if (active) setReview({ packet, pdf }) })
      .catch((issue: unknown) => { if (active) setPdfError(customerApiMessage(issue)) })
    return () => { active = false }
  }, [packet, pdfRetry])

  useEffect(() => {
    const controller = new AbortController()
    void api.evidence(incidentId, controller.signal).then((items) => {
      if (!controller.signal.aborted) setFiles(items.filter((file) => !isGeneratedApplication(file.originalName)))
    }).catch((issue: unknown) => {
      if (!controller.signal.aborted) setError(customerApiMessage(issue))
    })
    return () => controller.abort()
  }, [api, incidentId, reload])

  async function run(label: string, work: () => Promise<void>) {
    if (action.current || busy) return
    action.current = true
    setWorking(label)
    setError('')
    try {
      await work()
    } catch (issue) {
      setError(customerApiMessage(issue))
    } finally {
      action.current = false
      setWorking('')
    }
  }

  function upload(group: typeof groups[number], selected: File[]) {
    if (!selected.length || !files) return
    void run('원본 파일을 올리고 있어요.', async () => {
      const existing = new Set(files.filter((file) => file.documentType === group.type)
        .map((file) => `${file.originalName}:${file.sizeBytes}`))
      for (const file of selected) {
        if (!group.accept.split(',').some((extension) => file.name.toLowerCase().endsWith(extension))) {
          throw new Error(`${group.label}에 사용할 수 있는 형식은 ${group.formats}이에요.`)
        }
        if (isGeneratedApplication(file.name)) throw new Error('처음 작성한 피해구제신청서를 올려 주세요.')
        const key = `${file.name}:${file.size}`
        if (existing.has(key)) continue
        const mimeType = mimeTypes[file.name.toLowerCase().split('.').at(-1) ?? '']
        const uploaded = await api.upload(incidentId, file.slice(0, file.size, mimeType), file.name, group.type, draft.procedures.map((procedure) => applicationTypes[procedure]))
        setFiles((current) => [...(current ?? []), uploaded])
        update({ evidenceQuestionnaire: undefined })
        existing.add(key)
      }
    })
  }

  function readFiles() {
    void run('서류에서 신청 정보를 읽고 있어요.', async () => {
      const extractedApplication = await api.prepareFromEvidence(incidentId)
      if (!extractedApplication.relief) throw new Error(extractedApplication.warnings.at(-1) ?? '피해구제신청서를 확인해 주세요.')
      if (!evidenceNarrative(extractedApplication)) throw new Error('피해 경위가 보이는 신청서나 사건사고사실확인원을 올려 주세요.')
      const matched = matchEvidenceTransactions(draft, extractedApplication)
      if (!matched.some(({ matched }) => matched)) throw new Error('앞에서 고른 피해 거래가 첨부 서류에 있는지 확인해 주세요.')
      if (requestsCompensation && !matched.some(({ compensation }) => compensation)) {
        throw new Error('선택한 거래 중 무단 이체로 확인된 거래가 없어요. 피해 거래와 증빙을 확인해 주세요.')
      }
      update({ step: evidenceDetailsStep, extractedApplication })
    })
  }

  function recordAnswers(changes: EvidenceQuestionnaire) {
    update({ step: stage, evidenceQuestionnaire: { ...answers, ...changes } })
  }

  function editDetails() {
    setError('')
    update({ step: evidenceDetailsStep })
  }

  function editFiles() {
    setReview(undefined)
    setError('')
    update({ step: evidenceUploadStep, extractedApplication: undefined })
  }

  function editAnswers() {
    setReview(undefined)
    setError('')
    update({ step: evidenceQuestionnaireStep })
  }

  if (previewFile) {
    return <CustomerEvidenceScreen api={api} incidentId={incidentId} file={previewFile} onBack={() => setPreviewFile(undefined)} />
  }

  const missing = groups.filter((group) => 'required' in group && !files?.some((file) => file.documentType === group.type))
  const transfers = requestsRefund ? rows.map(({ transfer }) => transfer) : compensationTransfers
  const total = transfers.reduce((sum, item) => sum + item.amount, 0)
  const dateIssue = source && requestsCompensation ? compensationDateIssue(
    compensationTransfers.map(({ at }) => at.slice(0, 10)).filter(Boolean).sort()[0] ?? '',
    source.recognizedAt.slice(0, 10),
  ) : ''
  const refund = evidenceRefundAccount(draft)
  const canContinue = (!requestsRefund || Boolean(refund)) && !dateIssue
  const canSubmit = reviewing && Boolean(consent) && canContinue && (!requestsCompensation || Boolean(prepared))

  function originals(items: ApiEvidence[], remove = false) {
    return (
      <ul className="space-y-2">
        {items.map((file) => (
          <li key={file.evidenceFileId} className="flex items-center gap-2 border-t border-[#e0e8ef] pt-2 text-sm">
            <button type="button" className="min-h-10 flex-1 text-left font-semibold text-[#1264ad] [overflow-wrap:anywhere] underline"
              disabled={disabled} onClick={() => setPreviewFile(file)}>{file.originalName ?? '첨부 파일'}</button>
            {remove && <button type="button" className={secondaryButton} disabled={disabled}
              aria-label={`${file.originalName ?? '첨부 파일'} 삭제`}
              onClick={() => void run('파일을 삭제하고 있어요.', async () => {
                await api.deleteEvidence(incidentId, file.evidenceFileId)
                setFiles((current) => current?.filter((item) => item.evidenceFileId !== file.evidenceFileId))
                update({ evidenceQuestionnaire: undefined })
              })}>삭제</button>}
          </li>
        ))}
      </ul>
    )
  }

  return (
    <ApplicationStepLayout step={reviewing ? steps.review : stage}
      totalSteps={steps.totalSteps}
      title={reviewing ? '제출할 신청서와 서류를 확인해 주세요' : answering ? '비대면 금융사고 문진표'
        : confirming ? '피해 경위를 확인해 주세요' : '신청에 필요한 서류를 올려 주세요'}
      onBack={reviewing ? (requestsCompensation ? editAnswers : editDetails) : answering ? editDetails : confirming ? editFiles
        : () => update({ step: evidenceUploadStep - 1 })}
      backDisabled={disabled}
      onExit={disabled ? undefined : () => setModal('exit')}
      footer={reviewing ? (
        <button className={applicationButton} type="button" disabled={disabled || !canSubmit}
          onClick={() => {
            if (canSubmit) onSubmit(prepared ? { compensation: prepared.packet } : {}, transfers.length, total,
              prepared ? { compensation: prepared.pdf } : undefined)
          }}>동의하고 제출</button>
      ) : (
        <div className="grid grid-cols-[auto_minmax(0,1fr)] gap-2.5">
          <button className={secondaryButton} type="button" disabled={disabled} onClick={() => void save()}>임시 저장</button>
          <button className={applicationButton} type="button"
            disabled={disabled || !consent || (answering ? !questionnaireReady : confirming ? !canContinue : !files || Boolean(missing.length))}
            onClick={answering ? () => update({ step: evidenceReviewStep })
              : confirming ? () => update({ step: requestsCompensation ? evidenceQuestionnaireStep : evidenceReviewStep }) : readFiles}>
            {answering || (confirming && !requestsCompensation) ? '제출 서류 확인' : confirming ? '문진표 답변하기' : '첨부 서류 확인하기'}
          </button>
        </div>
      )}>
      <div className="space-y-4">
        {working && <p className={copy} role="status">{working}</p>}
        {error && <div className={card} role="alert">
          <p className={copy}>{error}</p>
          {!files && <button type="button" className={secondaryButton} onClick={() => { setError(''); setReload((value) => value + 1) }}>다시 불러오기</button>}
        </div>}
        {reviewing && source ? (
          <>
            <section className={card}>
              <h3 className="font-bold">신청할 절차</h3>
              {requestsRefund && <p className={copy}>피해구제 거래 {transfers.length}건 · {won(total)}</p>}
              {requestsCompensation && <p className={copy}>책임분담 대상 거래 {compensationTransfers.length}건 · {won(compensationTransfers.reduce((sum, item) => sum + item.amount, 0))}</p>}
            </section>
            {requestsCompensation && (
              <label className={`${card} flex min-h-12 items-center gap-3 text-sm font-semibold break-keep`}>
                <input type="checkbox" className="size-5 shrink-0 accent-[#1975ce]" disabled={disabled}
                  checked={answers.unauthorizedTransferConfirmed === true}
                  onChange={(event) => recordAnswers({ unauthorizedTransferConfirmed: event.target.checked })} />
                {unauthorizedTransferDeclaration}
              </label>
            )}
            {requestsCompensation && (prepared ? <ReviewedPdfActions file={prepared.pdf} /> : packet && (pdfError
              ? <div role="alert" className={card}>
                <p className={copy}>{pdfError}</p>
                <button type="button" className={secondaryButton} disabled={disabled} onClick={() => setPdfRetry((retry) => retry + 1)}>PDF 다시 만들기</button>
              </div>
              : <p className={copy} role="status">답변을 반영한 PDF를 만들고 있어요.</p>))}
            <section className={card}>
              <h3 className="font-bold">올린 원본 파일</h3>
              {originals(files ?? [])}
              <div className="flex flex-wrap gap-2">
                {requestsCompensation && <button type="button" className={secondaryButton} disabled={disabled} onClick={editAnswers}>문진표 답변 수정</button>}
                <button type="button" className={secondaryButton} disabled={disabled} onClick={editDetails}>피해 경위 확인</button>
                <button type="button" className={secondaryButton} disabled={disabled} onClick={editFiles}>서류 다시 올리기</button>
              </div>
            </section>
            {canSubmit && <p className={`${card} ${copy}`}>{consent}</p>}
          </>
        ) : answering && source ? (
          <>
            <DocumentFormSection title="사고 관련 확인 사항">
              {questionnaireQuestions.map(({ key, field, options, other }, index) => {
                const selected = options.find((option) => option === answers[key])
                return (
                  <div key={key} className="space-y-2">
                    <FieldInput item={{ ...field, label: `${index + 1}. ${field.label}` }} value={selected ? questionnaireAnswers[selected] : ''}
                      question disabled={disabled} onChange={(label) => {
                        const value = options.find((option) => questionnaireAnswers[option] === label)
                        if (value) recordAnswers({ [key]: value })
                      }} />
                    {selected === 'OTHER' && other && (
                      <FieldInput item={other} value={answers[other.key] ?? ''} disabled={disabled}
                        onChange={(value) => recordAnswers({ [other.key]: value })} />
                    )}
                  </div>
                )
              })}
              <FieldInput item={{ ...questionnaireNotes, label: `7. ${questionnaireNotes.label}` }} disabled={disabled}
                value={answers[questionnaireNotes.key] ?? ''} onChange={(value) => recordAnswers({ [questionnaireNotes.key]: value })} />
            </DocumentFormSection>
          </>
        ) : confirming && source ? (
          <>
            <EvidenceIncidentReview source={source} refund={refund} requestsRefund={requestsRefund}
              compensationTransfers={requestsCompensation ? compensationTransfers : []} disabled={disabled}
              onChooseRefund={() => update({ refundAccount: draft.debitAccount })} onEditFiles={editFiles} />
            {(!source.police || (requestsCompensation && (source.warnings.length > 0 || dateIssue))) && (
              <section className={card} aria-label="서류 확인 안내">
                {requestsCompensation ? source.warnings.map((warning) => <p key={warning} className={copy}>{warning}</p>) :
                  <p className={copy}>사건사고사실확인원에서 읽지 못한 항목은 비워 두었어요.</p>}
                {dateIssue && <p className={copy}>{dateIssue}</p>}
              </section>
            )}
          </>
        ) : files ? (
          <>
            <p className={copy}>첨부 서류와 앞에서 선택한 거래로 신청서를 채워요. {requestsCompensation && '문진표 답변만 화면에서 선택해 주세요.'}</p>
            {groups.map((group) => {
              const uploaded = files.filter((file) => file.documentType === group.type)
              return (
                <section key={group.type} className={card}>
                  <h3 className="font-bold">{group.label} <span className={copy}>{'required' in group ? '필수' : '선택'}</span></h3>
                  <p className={copy}>{group.formats}</p>
                  <label className={`${secondaryButton} inline-flex cursor-pointer items-center focus-within:ring-2 focus-within:ring-[#1975ce] has-disabled:opacity-50`}>
                    파일 선택
                    <input type="file" multiple className="sr-only" aria-label={`${group.label} 파일 선택`}
                      accept={group.accept} disabled={disabled} onChange={(event) => {
                        upload(group, Array.from(event.target.files ?? []))
                        event.target.value = ''
                      }} />
                  </label>
                  {uploaded.length > 0 && originals(uploaded, true)}
                </section>
              )
            })}
          </>
        ) : !error && <p className={copy} role="status">첨부 파일을 불러오고 있어요.</p>}
      </div>
    </ApplicationStepLayout>
  )
}
