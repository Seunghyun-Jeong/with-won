import * as Dialog from '@radix-ui/react-dialog'
import { useEffect, useMemo, useRef, useState } from 'react'
import type { Draft, SaveApplicationDraft } from '@/application'
import { Icon } from '@/components/ui'
import { customerApiMessage, evidenceDocumentIssues, type ApiEvidence, type CustomerApi, type EvidenceDocumentIssue } from '@/customerApi'
import { applicationTypes } from '@/customerApplication'
import type { ApplicationApplicant } from '@/customerProfile'
import { useNavigation } from '@/navigation'
import { CustomerEvidencePreview } from '../cases/CustomerCaseDocuments'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'
import { BlockedNotice, blockedDocuments, DocumentNotices, mismatchedDocuments, documentsConfirmed, documentsPendingNotice, useDocumentConfirmations, usePrecheck } from './DocumentConfirmation'
import { documentRowLayout, secondaryButton } from './DocumentAttachments'
import { ReviewedPdfActions } from './DocumentSubmissionFlow'
import { evidenceCompensationRows, evidenceNarrative, evidenceOccurrenceDate, evidencePacket, evidenceTotalSteps,
  evidenceRequiredDocuments, evidenceResumeStep, evidenceReviewStep, evidenceSourceKey, evidenceUploadStep, isGeneratedApplication,
  matchEvidenceTransactions } from './evidenceApplication'
import { evidenceDocumentNames, type SubmitApplication } from './submissionDocuments'

const requiredFormats = { formats: 'PDF, JPG, PNG', accept: '.pdf,.jpg,.jpeg,.png', required: true } as const
const requiredGroups = evidenceRequiredDocuments.map((type) => ({ type, label: evidenceDocumentNames[type], ...requiredFormats }))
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

function belongsToGroup(file: ApiEvidence, group: UploadGroup) {
  return group.required ? file.documentType === group.type : otherTypes.has(file.documentType)
}

function otherDocumentType(filename: string, mimeType: string) {
  if (mimeType.startsWith('audio/')) return 'CALL_RECORDING'
  if (mimeType === 'text/plain') return 'TRANSCRIPT'
  if (/(?:이체|송금|입출금|거래)[\s_-]*(?:내역|확인)/.test(filename.normalize('NFC'))) return 'TRANSFER_HISTORY'
  return mimeType.startsWith('image/') ? 'PHOTO' : 'EVIDENCE'
}

export function EvidenceApplicationFlow({ draft, applicant, api, update, save, onSubmit, consent, busy }: {
  draft: Draft
  applicant: ApplicationApplicant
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
  const [precheck, setPrecheck] = usePrecheck(api, incidentId, files?.map(({ evidenceFileId }) => evidenceFileId).join(',') ?? '')
  const action = useRef(false)
  const attempted = useRef<string>(undefined)
  const errorFeedback = useRef<HTMLDivElement>(null)
  const documentFeedback = useRef<HTMLDivElement>(null)
  const disabled = Boolean(working || busy)
  const source = draft.extractedApplication
  const requestsCompensation = draft.procedures.includes('compensation')
  const requestsRefund = draft.procedures.includes('refund')
  const stage = evidenceResumeStep(draft)
  const reviewing = stage === evidenceReviewStep
  const uploading = !reviewing
  const { sheet, controls } = useDocumentConfirmations({ api, incidentId, precheck: uploading ? precheck : undefined, onChange: setPrecheck, disabled })
  const { debitAccount, transactions } = draft
  const ledger = draft.remote!.transactions
  const rows = useMemo(() => matchEvidenceTransactions({ debitAccount, transactions, remote: { transactions: ledger }, extractedApplication: source }),
    [debitAccount, transactions, ledger, source])
  const compensationTransfers = evidenceCompensationRows(rows).map(({ transfer }) => transfer)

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

  useEffect(() => {
    if (reviewing && error) errorFeedback.current?.focus()
  }, [error, reviewing])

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
          if (group.required) update({ extractedApplication: undefined, evidenceTransferConfirmed: undefined, evidenceSourceKey: undefined })
          existing.add(key)
        } catch (issue) {
          failures.push(`${file.name} · ${customerApiMessage(issue)}`)
        }
      }
      if (failures.length) throw new Error(failures.join('\n'))
    })
  }

  function editFiles() {
    setError('')
    setFiles(undefined)
    setReload((count) => count + 1)
    update({ step: evidenceUploadStep })
  }

  function openSubmission() {
    if (!documentsReady || !confirmed) return
    setError('')
    setDocumentIssues([])
    attempted.current = undefined
    // 서류 확인에서 값을 고쳤을 수 있어서 제출 단계에 들어갈 때마다 신청서 값을 새로 읽는다.
    update({ step: evidenceReviewStep, extractedApplication: undefined, evidenceSourceKey: undefined })
  }

  const attachmentKey = files ? evidenceSourceKey(files) : undefined
  const documentsReady = Boolean(attachmentKey)
  const confirmed = documentsConfirmed(precheck)
  const needsPreview = reviewing && Boolean(attachmentKey) && (!source || draft.evidenceSourceKey !== attachmentKey)

  function readFiles() {
    if (!attachmentKey) return
    attempted.current = attachmentKey
    void run('첨부 서류의 내용을 신청서에 옮기고 있어요.', async () => {
      const extractedApplication = await api.prepareFromEvidence(incidentId)
      setDocumentIssues([])
      update({ extractedApplication, evidenceSourceKey: attachmentKey })
    })
  }

  // 실패하면 같은 서류로 자동 재시도하지 않는다. 오류 카드의 버튼으로 다시 시도한다.
  useEffect(() => {
    if (needsPreview && attempted.current !== attachmentKey && !working && !busy) readFiles()
  })
  const blocked = blockedDocuments(precheck)
  const mismatched = mismatchedDocuments(precheck)
  const transfers = requestsRefund ? rows.map(({ transfer }) => transfer) : compensationTransfers
  const total = transfers.reduce((sum, item) => sum + item.amount, 0)
  const canSubmit = reviewing && documentsReady && confirmed && Boolean(consent)
  const title = reviewing ? '신청서와 첨부 서류를 제출해 주세요' : '제출할 서류를 첨부해 주세요'
  const previous = reviewing ? editFiles : () => update({ step: evidenceUploadStep - 1 })

  async function reviewPdf() {
    const { createApplicationPdf } = await import('./applicationPdf')
    const relief = source?.relief
    const packet = evidencePacket({ applicant: {
      name: applicant.name || relief?.name || '',
      birth: applicant.birthDate || relief?.birth || '',
      mobile: applicant.phone || relief?.mobile || '',
      email: applicant.email || relief?.email || '',
      debitAccount,
    }, police: source?.police ?? undefined,
      recognizedAt: source?.recognizedAt ?? '',
      occurrenceDate: source ? evidenceOccurrenceDate(source) : draft.occurrenceDate,
      narrative: (source ? evidenceNarrative(source) : '') || draft.story,
      compensationTransfers,
    }, draft.evidenceTransferConfirmed, consent ? [consent] : [], new Date().toISOString())
    return createApplicationPdf('compensation', packet)
  }

  function submitDocuments() {
    if (!canSubmit) return
    void run('신청을 접수하고 있어요.', async () => {
      setDocumentIssues([])
      await onSubmit({}, transfers.length, total)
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
              <Dialog.Root>
                  <Dialog.Trigger asChild>
                    <button type="button" disabled={disabled} aria-label={`${name} 미리보기`}
                      className="min-h-11 min-w-24 flex-1 text-left font-semibold text-[#0864ba] underline underline-offset-2 [overflow-wrap:anywhere] disabled:opacity-55">{name}</button>
                  </Dialog.Trigger>
                  <Dialog.Portal>
                    <Dialog.Overlay className="fixed inset-0 z-40 bg-black/55" />
                    <Dialog.Content
                      className="fixed top-[min(50dvh,420px)] left-1/2 z-50 max-h-[calc(min(100dvh,840px)-24px)] w-[calc(100%-24px)] max-w-[396px] -translate-x-1/2 -translate-y-1/2 overflow-y-auto rounded-2xl bg-white p-4 shadow-xl">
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
              <div className="flex shrink-0 items-center gap-2">
                {remove && controls(file.evidenceFileId)}
                {remove && <button type="button" className={secondaryButton} disabled={disabled}
                  aria-label={`${name} 삭제`}
                  onClick={() => void run('파일을 삭제하고 있어요.', async () => {
                    await api.deleteEvidence(incidentId, file.evidenceFileId)
                    setFiles((current) => current?.filter((item) => item.evidenceFileId !== file.evidenceFileId))
                    setDocumentIssues((current) => current.filter((issue) => issue.evidenceFileId !== file.evidenceFileId))
                    if (evidenceRequiredDocuments.some((type) => type === file.documentType)) {
                      update({ extractedApplication: undefined, evidenceTransferConfirmed: undefined, evidenceSourceKey: undefined })
                    }
                  })}>삭제</button>}
              </div>
              {[...blocked, ...mismatched].filter(({ evidenceFileId }) => evidenceFileId === file.evidenceFileId)
                .map((item) => <BlockedNotice key={item.evidenceFileId} blocked={item} className="basis-full" />)}
            </li>
          )
        })}
      </ul>
    )
  }

  return (
    <ApplicationStepLayout step={stage} totalSteps={evidenceTotalSteps} compactHeading={uploading} title={title}
      onBack={previous}
      backDisabled={disabled}
      onExit={disabled ? undefined : () => setModal('exit')}
      footer={
        <div className="space-y-2.5">
          {reviewing && working && <p className={copy} role="status">{working}</p>}
          {uploading && files && !documentsReady && <p id="required-attachments" className={copy}>
            필수 서류 3가지를 첨부해 주세요.
          </p>}
          {documentsReady && !confirmed && <p id="documents-unconfirmed" className={copy} role="status">{documentsPendingNotice}</p>}
          <div className="grid grid-cols-[auto_minmax(0,1fr)] gap-2.5">
            <button className={secondaryButton} type="button" disabled={disabled} onClick={() => void save()}>임시 저장</button>
            <button className={applicationButton} type="button" disabled={disabled || (reviewing ? !canSubmit : !documentsReady || !confirmed)}
              aria-describedby={reviewing && consent ? 'submission-consent'
                : uploading && files && !documentsReady ? 'required-attachments'
                  : documentsReady && !confirmed ? 'documents-unconfirmed' : undefined}
              onClick={reviewing ? submitDocuments : openSubmission}>
              {reviewing ? '동의하고 제출' : '제출'}
            </button>
          </div>
        </div>
      }>
      <div className="space-y-4">
        {working && !reviewing && <p className={copy} role="status">{working}</p>}
        {error && <div ref={errorFeedback} tabIndex={-1} className={card} role="alert">
          <p className={`${copy} whitespace-pre-line [overflow-wrap:anywhere]`}>{error}</p>
          {!files && <button type="button" className={secondaryButton} onClick={() => { setError(''); setReload((value) => value + 1) }}>다시 불러오기</button>}
          {files && needsPreview && <button type="button" className={secondaryButton} disabled={disabled} onClick={readFiles}>다시 시도</button>}
        </div>}
        {Boolean(documentIssues.length) && (
          <div ref={documentFeedback} tabIndex={-1} role="alert" className="space-y-3 rounded-xl border border-[#f2d0c4] bg-[#fff4ef] p-4">
            <p className="text-sm font-bold text-[#8d321d]">확인이 필요한 첨부 서류가 있어요.</p>
            {uploading ? <p className={copy}>아래 항목에서 파일별 안내를 확인해 주세요.</p> : issueList(documentIssues)}
          </div>
        )}
        {reviewing ? (
          <>
            <section className={card}>
              <h3 className="font-bold">제출할 원본 파일</h3>
              {files?.length ? originals(files) : files ? <p className={copy}>첨부한 파일이 없어요.</p>
                : !error && <p className={copy} role="status">첨부 파일을 불러오고 있어요.</p>}
            </section>
            {files && !documentsReady && !documentIssues.length && <p className={copy} role="status">필수 서류가 누락됐어요.</p>}
            {requestsCompensation && <ReviewedPdfActions procedure="compensation" loadFile={reviewPdf} />}
            {consent && <p id="submission-consent" className={copy}>{consent}</p>}
          </>
        ) : files ? (
          <section aria-label="제출 서류 목록" className="space-y-2">
            {groups.map((group) => {
              const uploaded = files.filter((file) => belongsToGroup(file, group))
              const issues = documentIssues.filter(({ documentType }) => documentType === group.type)
              const needsCheck = issues.length > 0 || [...blocked, ...mismatched].some(({ documentType }) => documentType === group.type)
              const status = needsCheck ? '확인 필요' : uploaded.length ? `첨부 ${uploaded.length}개` : group.required ? '필수' : '선택'
              const statusClass = needsCheck ? 'bg-[#fff1d2] text-[#8d321d]' : uploaded.length ? 'bg-[#e0f5ee] text-[#146450]'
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
        {uploading && files && precheck && (
          <DocumentNotices precheck={precheck} skipBlocked />
        )}
        {sheet}
      </div>
    </ApplicationStepLayout>
  )
}
