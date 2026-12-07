import * as Dialog from '@radix-ui/react-dialog'
import { useEffect, useMemo, useRef, useState } from 'react'
import type { Draft, SaveApplicationDraft } from '@/application'
import { Icon } from '@/components/ui'
import { customerApiMessage, evidenceDocumentIssues, type ApiEvidence, type CustomerApi, type EvidenceDocumentIssue } from '@/customerApi'
import { applicationTypes } from '@/customerApplication'
import { useNavigation } from '@/navigation'
import { CustomerEvidencePreview } from '../cases/CustomerCaseDocuments'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'
import { documentRowLayout, secondaryButton } from './DocumentAttachments'
import { DocumentFormSection, FieldInput } from './DocumentForm'
import { ReviewedPdfActions } from './DocumentSubmissionFlow'
import { EvidenceIncidentReview } from './EvidenceIncidentReview'
import { evidenceCompensationRows, evidenceDetailsStep, evidenceNarrative, evidenceOccurrenceDate, evidencePacket, evidenceProgress,
  evidenceQuestionnaireComplete, evidenceQuestionnaireStep, evidenceRefundAccount,
  evidenceRequiredDocuments, evidenceResumeStep, evidenceReviewStep, evidenceSourceKey, evidenceUploadStep, isGeneratedApplication,
  matchEvidenceTransactions, type EvidenceQuestionnaire } from './evidenceApplication'
import { questionnaireAnswers, questionnaireNotes, questionnaireQuestions,
  type SubmitApplication } from './submissionDocuments'

const requiredFormats = { formats: 'PDF, JPG, PNG', accept: '.pdf,.jpg,.jpeg,.png', required: true } as const
const requiredLabels = { RELIEF_APPLICATION: '피해구제신청서', INCIDENT_CONFIRMATION: '사건사고사실확인원', ID_CARD: '신분증 사본' }
const requiredGroups = evidenceRequiredDocuments.map((type) => ({ type, label: requiredLabels[type], ...requiredFormats }))
const otherGroup = {
  type: 'EVIDENCE',
  label: '기타 서류',
  formats: 'PDF, JPG, PNG, M4A, MP3, WAV, TXT',
  accept: '.pdf,.jpg,.jpeg,.png,.m4a,.mp3,.wav,.txt',
  required: false,
} as const
const groups = [...requiredGroups, otherGroup] as const
type UploadGroup = typeof groups[number]
const otherTypes = new Set(['TRANSFER_HISTORY', 'PHOTO', 'CALL_RECORDING', 'TRANSCRIPT', 'EVIDENCE'])
const card = 'space-y-3 rounded-2xl border border-[#e0e8ef] bg-white p-4'
const copy = 'text-sm leading-relaxed break-keep text-[#545d65]'
const mimeTypes: Record<string, string> = {
  pdf: 'application/pdf', jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png',
  m4a: 'audio/mp4', mp3: 'audio/mpeg', wav: 'audio/wav', txt: 'text/plain',
}
const emptyAnswers: EvidenceQuestionnaire = {}

function belongsToGroup(file: ApiEvidence, group: UploadGroup) {
  return group.required ? file.documentType === group.type : otherTypes.has(file.documentType)
}

function otherDocumentType(filename: string, mimeType: string) {
  if (mimeType.startsWith('audio/')) return 'CALL_RECORDING'
  if (mimeType === 'text/plain') return 'TRANSCRIPT'
  if (/(?:이체|송금|입출금|거래)[\s_-]*(?:내역|확인)/.test(filename.normalize('NFC'))) return 'TRANSFER_HISTORY'
  return mimeType.startsWith('image/') ? 'PHOTO' : 'EVIDENCE'
}

export function EvidenceApplicationFlow({ draft, api, update, save, onSubmit, consent, busy }: {
  draft: Draft
  api: CustomerApi
  update: (value: Partial<Draft>) => void
  save: SaveApplicationDraft
  onSubmit: SubmitApplication
  consent?: string
  busy?: boolean
}) {
  const { setModal } = useNavigation()
  const incidentId = draft.remote!.incidentId
  const [files, setFiles] = useState<ApiEvidence[]>()
  const [working, setWorking] = useState('')
  const [error, setError] = useState('')
  const [documentIssues, setDocumentIssues] = useState<EvidenceDocumentIssue[]>([])
  const [reload, setReload] = useState(0)
  const action = useRef(false)
  const documentFeedback = useRef<HTMLDivElement>(null)
  const disabled = Boolean(working || busy)
  const source = draft.extractedApplication
  const answers = draft.evidenceQuestionnaire ?? emptyAnswers
  const requestsCompensation = draft.procedures.includes('compensation')
  const requestsRefund = draft.procedures.includes('refund')
  const stage = evidenceResumeStep(draft)
  const progress = evidenceProgress(draft.procedures, stage)
  const reviewing = stage === evidenceReviewStep
  const answering = stage === evidenceQuestionnaireStep
  const confirming = stage === evidenceDetailsStep
  const uploading = stage === evidenceUploadStep
  const { debitAccount, transactions } = draft
  const ledger = draft.remote!.transactions
  const rows = useMemo(() => matchEvidenceTransactions({ debitAccount, transactions, remote: { transactions: ledger }, extractedApplication: source }),
    [debitAccount, transactions, ledger, source])
  const compensationTransfers = evidenceCompensationRows(rows).map(({ transfer }) => transfer)
  const questionnaireReady = evidenceQuestionnaireComplete(answers)
  const needsTransferConfirmation = confirming && requestsCompensation && answers.unauthorizedTransferConfirmed !== true

  useEffect(() => {
    const controller = new AbortController()
    void api.evidence(incidentId, controller.signal).then((items) => {
      if (!controller.signal.aborted) setFiles(items.filter((file) => !isGeneratedApplication(file.originalName)))
    }).catch((issue: unknown) => {
      if (!controller.signal.aborted) setError(customerApiMessage(issue))
    })
    return () => controller.abort()
  }, [api, incidentId, reload])

  useEffect(() => {
    if (documentIssues.length) documentFeedback.current?.focus()
  }, [documentIssues, uploading])

  async function run(label: string, work: () => Promise<void>) {
    if (action.current || busy) return
    action.current = true
    setWorking(label)
    setError('')
    try {
      await work()
    } catch (issue) {
      const problems = evidenceDocumentIssues(issue)
      if (problems.length) setDocumentIssues(problems)
      else setError(customerApiMessage(issue))
    } finally {
      action.current = false
      setWorking('')
    }
  }

  function upload(group: UploadGroup, selected: File[]) {
    if (!selected.length || !files) return
    void run('원본 파일을 올리고 있어요.', async () => {
      const existing = new Set(files.filter((file) => belongsToGroup(file, group))
        .map((file) => `${file.originalName}:${file.sizeBytes}`))
      const extensions = group.accept.split(',')
      const failures: string[] = []
      const procedures = draft.procedures.map((procedure) => applicationTypes[procedure])
      for (const file of selected) {
        try {
          if (file.size === 0) throw new Error('내용이 없는 파일이에요. 서류가 담긴 파일을 올려 주세요.')
          const extension = file.name.toLowerCase().match(/\.([^.]+)$/)?.[1] ?? ''
          if (!extensions.includes(`.${extension}`)) {
            throw new Error(`${group.formats} 파일을 선택해 주세요.`)
          }
          if (isGeneratedApplication(file.name)) throw new Error('작성된 신청서 PDF는 제출할 때 함께 저장돼요.')
          const key = `${file.name}:${file.size}`
          if (existing.has(key)) continue
          const mimeType = mimeTypes[extension]
          const documentType = group.required ? group.type : otherDocumentType(file.name, mimeType)
          const uploaded = await api.upload(incidentId, file.slice(0, file.size, mimeType), file.name, documentType, procedures)
          setFiles((current) => [...(current ?? []), uploaded])
          setDocumentIssues((current) => current.filter((issue) => issue.documentType !== group.type || issue.code !== 'MISSING_DOCUMENT'))
          if (group.required) update({ extractedApplication: undefined, evidenceQuestionnaire: undefined, evidenceSourceKey: undefined })
          existing.add(key)
        } catch (issue) {
          failures.push(`${file.name} · ${customerApiMessage(issue)}`)
        }
      }
      if (failures.length) throw new Error(failures.join('\n'))
    })
  }

  function readFiles() {
    if (!attachmentKey) return
    if (source && attachmentKey === draft.evidenceSourceKey && !documentIssues.length) {
      update({ step: evidenceDetailsStep })
      return
    }
    void run('첨부 서류의 종류와 내용을 확인하고 있어요.', async () => {
      const extractedApplication = await api.prepareFromEvidence(incidentId)
      setDocumentIssues([])
      update({ step: evidenceDetailsStep, extractedApplication, evidenceSourceKey: attachmentKey,
        evidenceQuestionnaire: !draft.evidenceSourceKey || draft.evidenceSourceKey === attachmentKey ? draft.evidenceQuestionnaire : undefined })
    })
  }

  function confirmDetails() {
    if (!canConfirm) return
    if (requestsCompensation) {
      update({ step: evidenceQuestionnaireStep, evidenceQuestionnaire: { ...answers, unauthorizedTransferConfirmed: true } })
    } else {
      update({ step: evidenceReviewStep })
    }
  }

  function editFiles() {
    setError('')
    setReload((count) => count + 1)
    update({ step: evidenceUploadStep })
  }

  function editAnswers() {
    setError('')
    update({ step: evidenceQuestionnaireStep })
  }

  function editDetails() {
    setError('')
    update({ step: evidenceDetailsStep })
  }

  const attachmentKey = files && evidenceSourceKey(files)
  const transfers = requestsRefund ? rows.map(({ transfer }) => transfer) : compensationTransfers
  const total = transfers.reduce((sum, item) => sum + item.amount, 0)
  const refund = evidenceRefundAccount(draft)
  const filesChanged = Boolean(files && draft.evidenceSourceKey && attachmentKey !== draft.evidenceSourceKey)
  const detailIssue = filesChanged ? '첨부 서류가 바뀌었어요. 서류를 다시 확인해 주세요.'
    : !rows.length ? '신청할 피해 거래를 선택해 주세요.' : ''
  const canConfirm = Boolean(source?.relief) && !detailIssue
  const canSubmit = reviewing && Boolean(consent && attachmentKey) && canConfirm
  const title = reviewing ? '제출할 신청서와 서류를 확인해 주세요'
    : answering ? '비대면 금융사고 문진표'
      : confirming ? '피해 경위를 확인해 주세요'
        : '제출할 서류를 첨부해 주세요'
  const previous = reviewing ? (requestsCompensation ? editAnswers : editDetails)
    : answering ? editDetails : confirming ? editFiles : () => update({ step: evidenceUploadStep - 1 })
  const next = answering ? () => update({ step: evidenceReviewStep }) : confirming ? confirmDetails : readFiles
  const nextEnabled = answering ? canConfirm && questionnaireReady : confirming ? canConfirm : Boolean(attachmentKey)

  function recordAnswers(changes: EvidenceQuestionnaire) {
    update({ step: stage, evidenceQuestionnaire: { ...answers, ...changes } })
  }

  async function reviewPdf() {
    if (!source?.relief || !consent) throw new Error('신청 내용을 불러오지 못했어요.')
    const { createApplicationPdf } = await import('./applicationPdf')
    const packet = evidencePacket({ applicant: { ...source.relief, debitAccount }, police: source.police ?? undefined,
      recognizedAt: source.recognizedAt, occurrenceDate: evidenceOccurrenceDate(source),
      narrative: evidenceNarrative(source), compensationTransfers,
    }, answers, [consent], new Date().toISOString())
    return createApplicationPdf('compensation', packet, true)
  }

  function submitDocuments() {
    void run('신청을 접수하고 있어요.', async () => {
      const issues = await onSubmit({}, transfers.length, total)
      if (issues?.length) setDocumentIssues(issues)
    })
  }

  function issueList(issues: EvidenceDocumentIssue[]) {
    return <ul className="space-y-2 text-sm leading-relaxed text-[#8d321d]">
      {issues.map((issue) => {
        const group = groups.find(({ type }) => type === issue.documentType)
        const filename = issue.fileName ?? files?.find(({ evidenceFileId }) => evidenceFileId === issue.evidenceFileId)?.originalName
        return <li key={`${issue.documentType}-${issue.evidenceFileId}-${issue.code}`} className="[overflow-wrap:anywhere]">
          <p className="font-semibold">{[!uploading && group?.label, filename].filter(Boolean).join(' · ')}</p>
          <p>{issue.message}</p>
        </li>
      })}
    </ul>
  }

  function originals(items: ApiEvidence[], remove = false) {
    return (
      <ul className="space-y-2">
        {items.map((file) => {
          const name = file.originalName ?? '첨부 파일'
          return (
            <li key={file.evidenceFileId} className="flex flex-wrap items-center gap-2 border-t border-[#e0e8ef] pt-2 text-sm">
              <span className="min-w-24 flex-1 font-semibold text-[#203b57] [overflow-wrap:anywhere]">{name}</span>
              <div className="flex shrink-0 gap-2">
                <Dialog.Root>
                  <Dialog.Trigger asChild>
                    <button type="button" className={secondaryButton} disabled={disabled}
                      aria-label={`${name} 미리보기`}>미리보기</button>
                  </Dialog.Trigger>
                  <Dialog.Portal>
                    <Dialog.Overlay className="fixed inset-0 z-40 bg-black/55" />
                    <Dialog.Content
                      className="fixed top-1/2 left-1/2 z-50 max-h-[90dvh] w-[calc(100%-24px)] max-w-3xl -translate-x-1/2 -translate-y-1/2 overflow-y-auto rounded-2xl bg-white p-4 shadow-xl">
                      <div className="mb-3 flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <Dialog.Title className="font-bold text-[#203b57]">첨부 서류 미리보기</Dialog.Title>
                          <Dialog.Description className={`mt-1 ${copy} [overflow-wrap:anywhere]`}>{name}</Dialog.Description>
                        </div>
                        <Dialog.Close asChild>
                          <button type="button" className={`${secondaryButton} shrink-0`}>닫기</button>
                        </Dialog.Close>
                      </div>
                      <CustomerEvidencePreview api={api} incidentId={incidentId} file={file} title={name} />
                    </Dialog.Content>
                  </Dialog.Portal>
                </Dialog.Root>
                {remove && <button type="button" className={secondaryButton} disabled={disabled}
                  aria-label={`${name} 삭제`}
                  onClick={() => void run('파일을 삭제하고 있어요.', async () => {
                    await api.deleteEvidence(incidentId, file.evidenceFileId)
                    setFiles((current) => current?.filter((item) => item.evidenceFileId !== file.evidenceFileId))
                    setDocumentIssues((current) => current.filter((issue) => issue.evidenceFileId !== file.evidenceFileId))
                    if (evidenceRequiredDocuments.some((type) => type === file.documentType)) {
                      update({ extractedApplication: undefined, evidenceQuestionnaire: undefined, evidenceSourceKey: undefined })
                    }
                  })}>삭제</button>}
              </div>
            </li>
          )
        })}
      </ul>
    )
  }

  return (
    <ApplicationStepLayout {...progress} compactHeading={uploading} title={title}
      onBack={previous}
      backDisabled={disabled}
      onExit={disabled ? undefined : () => setModal('exit')}
      footer={
        <div className="space-y-2.5">
          {needsTransferConfirmation && nextEnabled && <p id="transfer-confirmation" className={copy}>
            다음 버튼을 누르면 표시된 책임분담 대상 거래를 직접 실행하거나 승인한 사실이 없음을 확인해요.
          </p>}
          <div className="grid grid-cols-[auto_minmax(0,1fr)] gap-2.5">
            <button className={secondaryButton} type="button" disabled={disabled} onClick={() => void save()}>임시 저장</button>
            <button className={applicationButton} type="button" disabled={disabled || (reviewing ? !canSubmit : !nextEnabled)}
              aria-describedby={needsTransferConfirmation && nextEnabled ? 'transfer-confirmation' : undefined}
              onClick={reviewing ? submitDocuments : next}>
              {reviewing ? '동의하고 제출' : answering || (confirming && !requestsCompensation) ? '제출 서류 확인'
                : needsTransferConfirmation ? '확인하고 문진표 답변하기' : confirming ? '문진표 답변하기' : '첨부 내용 확인'}
            </button>
          </div>
        </div>
      }>
      <div className="space-y-4">
        {working && <p className={copy} role="status">{working}</p>}
        {error && <div className={card} role="alert">
          <p className={`${copy} whitespace-pre-line [overflow-wrap:anywhere]`}>{error}</p>
          {!files && <button type="button" className={secondaryButton} onClick={() => { setError(''); setReload((value) => value + 1) }}>다시 불러오기</button>}
        </div>}
        {Boolean(documentIssues.length) && (
          <div ref={documentFeedback} tabIndex={-1} role="alert" className="space-y-3 rounded-xl border border-[#f2d0c4] bg-[#fff4ef] p-4">
            <p className="text-sm font-bold text-[#8d321d]">확인이 필요한 첨부 서류가 있어요.</p>
            {uploading ? <p className={copy}>아래 항목에서 파일별 안내를 확인해 주세요.</p> : <>
              {issueList(documentIssues)}
              <button type="button" className={secondaryButton} disabled={disabled} onClick={editFiles}>첨부 서류 수정</button>
            </>}
          </div>
        )}
        {reviewing ? (
          <>
            <section className={card}>
              <h3 className="font-bold">제출할 원본 파일</h3>
              {files ? originals(files) : !error && <p className={copy} role="status">첨부 파일을 불러오고 있어요.</p>}
            </section>
            {requestsCompensation && <ReviewedPdfActions procedure="compensation" loadFile={reviewPdf} />}
            {detailIssue && <p className={copy} role="alert">{detailIssue}</p>}
            {consent && <p className={copy}>{consent}</p>}
          </>
        ) : answering ? (
          <>
            {detailIssue && <p className={copy} role="alert">{detailIssue}</p>}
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
            {detailIssue && <p role="alert" className={`${card} ${copy} text-[#a23a19]`}>{detailIssue}</p>}
            {source.relief && !source.police && (
              <p className={copy}>사건사고사실확인원에서 읽지 못한 신고 정보는 비워 두었어요.</p>
            )}
            <EvidenceIncidentReview source={source} refund={refund} requestsRefund={requestsRefund}
              compensationTransfers={requestsCompensation ? compensationTransfers : []} disabled={disabled}
              onEditFiles={editFiles} />
            {!rows.length && (
              <button type="button" className={secondaryButton} disabled={disabled} onClick={() => update({ step: 4 })}>피해 거래 다시 선택</button>
            )}
          </>
        ) : files ? (
          <section aria-label="제출 서류 목록" className="space-y-2">
            {groups.map((group) => {
              const uploaded = files.filter((file) => belongsToGroup(file, group))
              const issues = documentIssues.filter(({ documentType }) => documentType === group.type)
              const status = issues.length ? '확인 필요' : uploaded.length ? `첨부 ${uploaded.length}개` : group.required ? '첨부 필요' : '선택'
              const statusClass = issues.length ? 'bg-[#fff1d2] text-[#8d321d]' : uploaded.length ? 'bg-[#e0f5ee] text-[#146450]'
                : group.required ? 'bg-[#fff1d2] text-[#7d5005]' : 'bg-[#f4f7fa] text-[#586572]'
              return (
                <div key={group.type} className="rounded-2xl border border-[#e0e8ef] bg-white">
                  <label className={`${documentRowLayout} cursor-pointer rounded-2xl hover:bg-[#f4f7fa] focus-within:outline-2 focus-within:outline-[#1975ce] has-disabled:opacity-50`}>
                    <span aria-hidden="true" className="shrink-0 text-[#1975ce]"><Icon name="file" size={20} /></span>
                    <span className="min-w-0 flex-1 text-sm leading-snug font-bold break-keep">{group.label}</span>
                    <span id={`evidence-status-${group.type}`} className={`shrink-0 rounded-md px-2 py-1 text-xs font-bold ${statusClass}`}>{status}</span>
                    <span aria-hidden="true" className="shrink-0 text-[#68727b]"><Icon name="arrow" size={14} /></span>
                    <input type="file" multiple className="sr-only" aria-label={`${group.label} 파일 선택`}
                      aria-describedby={`evidence-status-${group.type}${issues.length ? ` evidence-issues-${group.type}` : ''}`}
                      accept={group.accept} disabled={disabled} onChange={(event) => {
                        upload(group, Array.from(event.target.files ?? []))
                        event.target.value = ''
                      }} />
                  </label>
                  {uploaded.length > 0 && <div className="px-3 pb-3">{originals(uploaded, true)}</div>}
                  {issues.length > 0 && <div id={`evidence-issues-${group.type}`} className="px-3 pb-3">{issueList(issues)}</div>}
                </div>
              )
            })}
          </section>
        ) : !error && <p className={copy} role="status">첨부 파일을 불러오고 있어요.</p>}
      </div>
    </ApplicationStepLayout>
  )
}
