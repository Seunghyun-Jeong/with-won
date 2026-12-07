import * as Dialog from '@radix-ui/react-dialog'
import { useEffect, useRef, useState } from 'react'
import { applicationProcedures, store, type Draft, type Procedure, type SaveApplicationDraft } from '@/application'
import { Icon } from '@/components/ui'
import type { ApplicationApplicant } from '@/customerProfile'
import { customerApiMessage, type ApiEvidence, type CustomerApi, type Precheck } from '@/customerApi'
import { applicationTypes } from '@/customerApplication'
import { useNavigation } from '@/navigation'
import { historyCard, historyCopy, historySecondary } from '../cases/HistoryLayout'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'
import {
  AttachmentPicker,
  AttachmentPreview,
  documentRowLayout,
  inputStyle,
  mutedText,
  secondaryButton,
  SupplementEditor,
} from './DocumentAttachments'
import { FormEditor, Snapshot } from './DocumentForm'
import { ResponsivePdfPreview } from './ResponsivePdfPreview'
import { loadAttachment } from './attachmentStore'
import {
  applicationNames,
  documentDescriptions,
  documentKeys,
  documentNames,
  formModel,
  refundDeclaration,
  requiredAttachmentKeys,
  requiredConsents,
  testDate,
  type AttachmentKey,
  type DocumentDraft,
  type DocumentKey,
  type PackageSnapshot,
  type ReviewedPdfs,
  type SupplementName,
  type TestPackages,
  type TestSignature,
} from './submissionDocuments'

const card = 'rounded-2xl border border-[#e0e8ef] bg-white p-4'
const documentRow = `${documentRowLayout} rounded-2xl border border-[#e0e8ef] bg-white`
const checklist =
  'flex cursor-pointer items-start gap-2.5 rounded-xl bg-[#f4f7fa] p-3 text-sm font-semibold break-keep'
const checkbox = 'mt-0.5 size-4 shrink-0 accent-[#1975ce]'
type PdfReviewInput = { procedure: Procedure; packet: PackageSnapshot; signature: TestSignature }
type PdfReview = { packages: TestPackages; files: ReviewedPdfs }
type PdfReviewState = { input: string; attempt: number } & ({ review: PdfReview } | { error: string })

export function ReviewedPdfActions({ procedure, file, loadFile, caseDocument }: {
  procedure: Procedure
  file?: Blob
  loadFile?: () => Promise<Blob>
  caseDocument?: { title?: string; filename: string; originalName?: string }
}) {
  const title = caseDocument?.title ?? documentNames[procedure]
  const fitToApp = Boolean(caseDocument) || procedure === 'compensation'
  const actionClass = caseDocument ? `${historySecondary} px-2! whitespace-nowrap` : secondaryButton
  const [generated, setGenerated] = useState<Blob>()
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const pendingFile = useRef<Promise<Blob> | undefined>(undefined)
  const pdf = file ?? generated
  const [source, setSource] = useState<{ file: Blob; url: string }>()
  const url = source?.file === pdf ? source?.url : undefined
  useEffect(() => {
    if (!pdf) return
    const source = URL.createObjectURL(pdf)
    setSource({ file: pdf, url: source })
    return () => URL.revokeObjectURL(source)
  }, [pdf])

  function requestPdf() {
    if (pdf) return Promise.resolve(pdf)
    if (!loadFile) return
    if (pendingFile.current) return pendingFile.current
    setLoading(true)
    setError('')
    const request = Promise.resolve().then(loadFile).then((blob) => {
      setGenerated(blob)
      return blob
    }).catch((issue: unknown) => {
      setError(customerApiMessage(issue))
      throw issue
    }).finally(() => {
      pendingFile.current = undefined
      setLoading(false)
    })
    pendingFile.current = request
    return request
  }

  function openPreview(open: boolean) {
    if (open) void requestPdf()?.catch(() => undefined)
  }

  function downloadCasePdf(filename: string) {
    void requestPdf()?.then((blob) => {
      const downloadUrl = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = downloadUrl
      link.download = filename
      link.click()
      window.setTimeout(() => URL.revokeObjectURL(downloadUrl), 1000)
    }).catch(() => undefined)
  }

  return (
    <section aria-label={caseDocument ? `${title} PDF` : title}
      className={caseDocument ? `${historyCard} space-y-2` : 'space-y-2 rounded-xl border border-[#e0e8ef] p-3'}>
      {caseDocument ? (
        <header className="min-h-10 space-y-1">
          <h3 className="text-sm leading-5 font-bold break-keep text-[#203b57]">{title} PDF</h3>
          {caseDocument.originalName && <p className="truncate text-sm leading-4 text-[#545d65]">{caseDocument.originalName}</p>}
        </header>
      ) : <h4 className="text-sm font-bold text-[#203b57]">{title}</h4>}
      <div className={caseDocument ? 'grid grid-cols-2 gap-2' : 'flex flex-wrap gap-2'}>
        <Dialog.Root onOpenChange={openPreview}>
          <Dialog.Trigger asChild>
            <button type="button" className={actionClass} disabled={!url && !loadFile}>PDF 읽기</button>
          </Dialog.Trigger>
          {(url || loadFile) && (
            <Dialog.Portal>
              <Dialog.Overlay className="fixed inset-0 z-40 bg-black/55" />
              <Dialog.Content aria-describedby={undefined}
                className={`fixed left-1/2 z-50 flex w-[calc(100%-24px)] -translate-x-1/2 -translate-y-1/2 flex-col gap-3 rounded-2xl bg-white shadow-xl ${fitToApp
                  ? 'top-[min(50dvh,420px)] h-[calc(min(100dvh,840px)-24px)] max-w-[396px] overflow-hidden p-3'
                  : 'top-1/2 max-h-[90dvh] max-w-3xl p-4'}`}>
                <div className={`flex shrink-0 items-center justify-between gap-2 ${caseDocument ? 'min-h-12' : ''}`}>
                  <Dialog.Title className="min-w-0 font-bold break-keep">{title} PDF</Dialog.Title>
                  <Dialog.Close asChild>
                    <button type="button" className={`${secondaryButton} shrink-0`}>닫기</button>
                  </Dialog.Close>
                </div>
                {url ? <>
                  {fitToApp && pdf ? (
                    <ResponsivePdfPreview file={pdf} title={title} zoomable={Boolean(caseDocument) && procedure === 'compensation'} />
                  ) : (
                    <iframe className="h-[min(70dvh,720px)] min-h-0 w-full rounded-lg border border-[#e0e8ef]"
                      title={`${title} PDF 미리보기`} src={url} />
                  )}
                  {!caseDocument && <a className="self-start text-sm font-semibold text-[#1264ad] underline" href={url}
                    target="_blank" rel="noreferrer">새 탭에서 열기</a>}
                </> : error ? <div className="space-y-2">
                  <p className={mutedText} role="alert">{error}</p>
                  {!caseDocument && <button type="button" className={secondaryButton} onClick={() => openPreview(true)}>PDF 다시 만들기</button>}
                </div> : <p className={mutedText} role="status">PDF 준비 중</p>}
              </Dialog.Content>
            </Dialog.Portal>
          )}
        </Dialog.Root>
        {caseDocument ? (
          <button type="button" className={actionClass} disabled={loading || (!pdf && !loadFile)}
            onClick={() => downloadCasePdf(caseDocument.filename)}>PDF 다운로드</button>
        ) : url ? (
          <a className={`${secondaryButton} inline-flex items-center`} href={url}
            download={`${title}.pdf`}>PDF 다운로드</a>
        ) : (
          <button type="button" className={secondaryButton} disabled>PDF 다운로드</button>
        )}
      </div>
      {caseDocument && error && <p className={historyCopy} role="alert">{error}</p>}
    </section>
  )
}

async function createReview(input: PdfReviewInput[]): Promise<PdfReview> {
  const { createApplicationPdf } = await import('./applicationPdf')
  const packages: TestPackages = {}
  const files: ReviewedPdfs = {}
  const preparedAt = new Date().toISOString()
  for (const { procedure, packet, signature } of input) {
    const completed = {
      ...packet,
      signature: { ...signature, signedAt: signature.signedAt || preparedAt },
      submittedAt: preparedAt,
    }
    packages[procedure] = completed
    files[procedure] = await createApplicationPdf(procedure, completed)
  }
  return { packages, files }
}
const statusClass: Record<string, string> = {
  '제출 완료': 'bg-[#e0f5ee] text-[#146450]',
  '준비 완료': 'bg-[#e0f5ee] text-[#146450]',
  '확인 필요': 'bg-[#fff1d2] text-[#7d5005]',
  '첨부 필요': 'bg-[#fff1d2] text-[#7d5005]',
  '작성 필요': 'bg-[#eaf3fd] text-[#185d9c]',
}

type Editor = DocumentKey | `supplement-${Procedure}`
type SavedSignature = TestSignature & { version: string }

function ProcedureSign({
  procedure,
  name,
  signature,
  changed,
  onSign,
}: {
  procedure: Procedure
  name: string
  signature?: SavedSignature
  changed: boolean
  onSign: (signature: TestSignature) => void
}) {
  const [agreed, setAgreed] = useState<boolean[]>([])
  const [reviewed, setReviewed] = useState(false)
  const [typedName, setTypedName] = useState('')
  const signerName = typedName.trim()
  const nameMismatch = signerName !== '' && signerName !== name
  const consents = requiredConsents[procedure]

  return (
    <section className={`${card} space-y-3`}>
      <h3 className="font-bold text-[#203b57]">{applicationNames[procedure]}</h3>
      {signature ? (
        <p role="status" className="text-sm font-bold text-[#146450]">
          서명 완료 · {testDate.format(new Date(signature.signedAt))} · {signature.name}
        </p>
      ) : (
        <>
          {changed && (
            <p role="status" className="text-sm font-bold text-[#a23a19]">
              서명한 내용이 바뀌었어요. 내용을 다시 확인하고 서명해 주세요.
            </p>
          )}
          {consents.map((consent, index) => (
            <label key={consent} className={checklist}>
              <input
                type="checkbox"
                className={checkbox}
                checked={agreed[index] ?? false}
                onChange={(event) => {
                  const next = [...agreed]
                  next[index] = event.target.checked
                  setAgreed(next)
                }}
              />
              {consent} (필수)
            </label>
          ))}
          {procedure === 'refund' && <p className={mutedText}>{refundDeclaration}</p>}
          <label className={checklist}>
            <input
              type="checkbox"
              className={checkbox}
              checked={reviewed}
              onChange={(event) => setReviewed(event.target.checked)}
            />
            신청 내용과 첨부 서류를 확인했어요.
          </label>
          <label className="block space-y-1.5 text-sm font-bold">
            <span>서명할 신청인 성명</span>
            <input
              className={inputStyle}
              autoComplete="off"
              value={typedName}
              onChange={(event) => setTypedName(event.target.value)}
              aria-invalid={nameMismatch}
              aria-describedby={nameMismatch ? `${procedure}-signer-error` : undefined}
            />
          </label>
          {nameMismatch && (
            <p id={`${procedure}-signer-error`} className="text-xs text-[#a23a19]">신청서의 성명과 같게 입력해 주세요.</p>
          )}
          <button
            type="button"
            className={secondaryButton}
            disabled={
              !signerName || nameMismatch || !reviewed || !consents.every((_, index) => agreed[index])
            }
            onClick={() => onSign({ name: signerName, signedAt: new Date().toISOString(), consents })}
          >
            서명하기
          </button>
        </>
      )}
    </section>
  )
}

export function DocumentSubmissionFlow({
  draft,
  applicant,
  update,
  save,
  submitted,
  onSubmit,
  busy,
  submissionConsent,
  api,
}: {
  draft: Draft
  applicant: ApplicationApplicant
  update: (value: Partial<Draft>) => void
  save: SaveApplicationDraft
  submitted: TestPackages
  onSubmit: (packages: TestPackages, transactionCount: number, total: number, pdfs?: ReviewedPdfs) => void
  busy?: boolean
  submissionConsent?: string
  api?: CustomerApi
}) {
  const { back, setModal } = useNavigation()
  const [editor, setEditor] = useState<Editor>()
  const [editingDocuments, setEditingDocuments] = useState<DocumentDraft>()
  const [editorExit, setEditorExit] = useState(false)
  const [signatures, setSignatures] = useState<Partial<Record<Procedure, SavedSignature>>>({})
  const [revised, setRevised] = useState<Partial<Record<Procedure, boolean>>>({})
  const [agreement, setAgreement] = useState('')
  const [pdfState, setPdfState] = useState<PdfReviewState>()
  const [pdfAttempt, setPdfAttempt] = useState(0)
  const [precheck, setPrecheck] = useState<Precheck>()
  const [extraFiles, setExtraFiles] = useState<ApiEvidence[]>([])
  const [file, setFile] = useState<File>()
  const [extraType, setExtraType] = useState('EVIDENCE')
  const [extraBusy, setExtraBusy] = useState(false)
  const [extraError, setExtraError] = useState('')
  const [origin, setOrigin] = useState(8)
  const [selectedSupplement, setSelectedSupplement] = useState<SupplementName>('진술조서')
  const editorContent = useRef<HTMLDivElement>(null)
  const { step } = draft
  const documents = editingDocuments ?? draft.documents
  const remoteId = draft.remote?.incidentId
  const [filesChanged, setFilesChanged] = useState(0)
  useEffect(() => {
    if (!api || remoteId === undefined) return
    const controller = new AbortController()
    const client = api
    function refresh() {
      if (remoteId === undefined || document.visibilityState === 'hidden') return
      client.prechecks(remoteId, controller.signal).then((report) => {
        if (!controller.signal.aborted) setPrecheck(report)
      }).catch(() => {})
    }
    api.evidence(remoteId, controller.signal).then((items) => {
      if (!controller.signal.aborted) setExtraFiles(items.filter(({ documentType }) => !['ID_CARD', 'INCIDENT_CONFIRMATION'].includes(documentType)))
    }).catch(() => {})
    refresh()
    const timer = window.setInterval(refresh, 4000)
    return () => { controller.abort(); window.clearInterval(timer) }
  }, [api, remoteId, filesChanged, draft.remote?.version])
  const { attachments } = documents
  const [checkedAttachments, setCheckedAttachments] = useState<{
    source: typeof attachments
    missing: AttachmentKey[]
  }>()
  useEffect(() => {
    let active = true
    void Promise.all(
      requiredAttachmentKeys.map(async (key) => {
        const file = attachments[key]
        return Boolean(file && (await loadAttachment(file.id).catch(() => undefined)))
      }),
    ).then((present) => {
      if (active) {
        const missing = requiredAttachmentKeys.filter((_, index) => !present[index])
        setCheckedAttachments({ source: attachments, missing })
      }
    })
    return () => {
      active = false
    }
  }, [attachments])

  const model = formModel({ ...draft, documents }, applicant)
  const hasPriorSubmission = Boolean(submitted.refund || submitted.compensation)
  const unsigned = draft.procedures.filter((procedure) => !submitted[procedure])
  const nextProcedure = unsigned[0]
  const missingAttachments = checkedAttachments?.source === attachments ? checkedAttachments.missing : undefined
  const attachment = (key: AttachmentKey) =>
    missingAttachments?.includes(key) ? undefined : attachments[key]
  const readyForSign = Boolean(nextProcedure && missingAttachments?.length === 0 && model.canSubmit(nextProcedure))
  const canSign = (procedure: Procedure) => readyForSign && model.canSubmit(procedure)
  const readyForServerSubmission = Boolean(submissionConsent && unsigned.length && missingAttachments?.length === 0
    && model.ready('refund') && unsigned.every((procedure) => model.canSubmit(procedure)))
  const agreementVersion = draft.remote ? JSON.stringify(unsigned.map(model.packet)) : ''
  const version = (procedure: Procedure) => JSON.stringify(model.packet(procedure))
  const validSignature = (procedure: Procedure) =>
    signatures[procedure]?.version === version(procedure) && canSign(procedure)
      ? signatures[procedure]
      : undefined
  const canPrepare = draft.remote ? readyForServerSubmission : unsigned.length > 0 && unsigned.every(validSignature)
  const pdfInput = canPrepare && step >= 9 && !editor
    ? JSON.stringify(unsigned.flatMap((procedure) => {
        const signature = draft.remote
          ? { name: applicant.name, signedAt: '', consents: [submissionConsent ?? ''] }
          : validSignature(procedure)
        return signature ? [{ procedure, packet: model.packet(procedure), signature }] : []
      }))
    : undefined
  const currentPdfState = pdfInput && pdfState?.input === pdfInput && pdfState.attempt === pdfAttempt ? pdfState : undefined
  const reviewed = currentPdfState && 'review' in currentPdfState ? currentPdfState.review : undefined

  useEffect(() => {
    if (!pdfInput) return
    const identity = { input: pdfInput, attempt: pdfAttempt }
    const input = JSON.parse(pdfInput) as PdfReviewInput[]
    let active = true
    void createReview(input).then(
      (review) => { if (active) setPdfState({ ...identity, review }) },
      () => {
        if (active) setPdfState({ ...identity, error: 'PDF를 불러오지 못했어요. 다시 시도해 주세요.' })
      },
    )
    return () => { active = false }
  }, [pdfInput, pdfAttempt])

  function commitDocuments(next: DocumentDraft, destination = step) {
    const nextModel = formModel({ ...draft, documents: next }, applicant)
    applicationProcedures.forEach((procedure) => {
      if (
        signatures[procedure] &&
        (!nextModel.canSubmit(procedure) ||
          signatures[procedure]?.version !== JSON.stringify(nextModel.packet(procedure)))
      ) {
        setSignatures((previous) => ({ ...previous, [procedure]: undefined }))
        setRevised((previous) => ({ ...previous, [procedure]: true }))
      }
    })
    update({ documents: next, step: destination })
  }

  function changeField(key: string, value: string) {
    if (value === model.value({ key, label: '' })) return
    const values = { ...documents.values, [key]: value }
    if (key === 'incident') values.incidentTime = ''
    else if (value === model.defaults[key] && !(key in draft.documents.values)) delete values[key]
    setEditingDocuments({ ...documents, values })
  }

  function open(next: Editor) {
    setOrigin(step)
    setSelectedSupplement('진술조서')
    setEditingDocuments(draft.documents)
    setEditor(next)
  }

  function close(destination = origin, next = documents) {
    commitDocuments(next, destination)
    setEditor(undefined)
    setEditingDocuments(undefined)
    setEditorExit(false)
  }

  function exitEditor() {
    if (JSON.stringify(documents) !== JSON.stringify(draft.documents)) setEditorExit(true)
    else close(8, draft.documents)
  }

  async function saveEditor(destination?: number) {
    if (!await save({ ...draft, documents, step: destination ?? step }, destination === undefined)) return
    const saved = draft.remote ? store.getState().application.documents : documents
    if (destination === undefined) commitDocuments(saved)
    else close(destination, saved)
  }

  function previous() {
    if (editor) close()
    else if (step === 8 && hasPriorSubmission) setModal('exit')
    else back()
  }

  function submit() {
    if (busy || !reviewed || !canPrepare || (draft.remote && agreement !== agreementVersion)) return
    onSubmit(reviewed.packages, model.selected.length, model.totalAmount, reviewed.files)
  }

  const documentIssue = (key: DocumentKey) => {
    if (key === 'refund') return model.noticeIssue
    if (key === 'compensation') return model.noticeIssue || model.compensationIssue || model.compensationTimeIssue
    return ''
  }

  const status = (key: DocumentKey) => {
    if (key === 'id' || key === 'police') return attachment(key) ? '준비 완료' : '첨부 필요'
    if (submitted[key]) return '제출 완료'
    if (documentIssue(key)) return '확인 필요'
    if (!model.ready(key)) return '작성 필요'
    return '준비 완료'
  }

  const heading = editor
    ? editor.startsWith('supplement-')
      ? '보완 서류'
      : documentNames[editor as DocumentKey]
    : step === 8
      ? '제출할 서류를 준비해요'
      : step === 9
        ? '제출 서류를 확인해요'
        : '신청별로 동의하고 서명해요'

  const supplementProcedure = editor === 'supplement-refund' ? 'refund'
    : editor === 'supplement-compensation' ? 'compensation' : undefined
  const attachmentEditor = editor === 'id' || editor === 'police'
  const missingFields = (() => {
    if (!editor) return []
    if (editor === 'id' || editor === 'police') {
      return attachment(editor) ? [] : [{ key: editor, label: documentNames[editor] }]
    }
    if (editor === 'supplement-refund' || editor === 'supplement-compensation') {
      const procedure = editor === 'supplement-refund' ? 'refund' : 'compensation'
      return Object.entries(documents.supplements[procedure] ?? {}).flatMap(([name, file]) =>
        file ? [] : [{ key: name, label: name }],
      )
    }
    const required = model.missingRequired(editor)
    return required.filter(({ key }, index) => required.findIndex((item) => item.key === key) === index)
  })()
  const canSaveEditor = missingFields.length === 0
    && (!attachmentEditor || missingAttachments !== undefined)

  function focusEditorField(key: string) {
    const field = editorContent.current?.querySelector<HTMLElement>(
      `[data-document-field="${CSS.escape(key)}"]`,
    )
    const control = field?.querySelector<HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement | HTMLButtonElement>(
      'input:not([type="hidden"]):not([type="file"]):enabled, textarea:enabled, select:enabled, button:enabled',
    )
    field?.scrollIntoView({ block: 'center', inline: 'nearest' })
    control?.focus({ preventScroll: true })
    if (control instanceof HTMLButtonElement) {
      control.click()
    } else if (control instanceof HTMLSelectElement) {
      try {
        control.showPicker?.()
      } catch {
        // Browsers that restrict opening the list still focus the control.
      }
    }
  }

  function focusMissingField(key: string) {
    if (supplementProcedure && selectedSupplement !== key) {
      setSelectedSupplement(key as SupplementName)
      requestAnimationFrame(() => focusEditorField(key))
    } else {
      focusEditorField(key)
    }
  }

  function documentList() {
    return (
      <div className="space-y-4">
        {hasPriorSubmission && (
          <p className={mutedText}>
            이미 제출한 신청은 저장된 서류를 사용해요. 여기서 수정한 내용은 남은 신청에 반영돼요.
          </p>
        )}
        <section aria-label="제출 서류 목록" className="space-y-2">
          {documentKeys.filter((key) => !draft.remote || unsigned.includes('compensation')
            || key !== 'compensation').map((key) => {
            const state = status(key)
            const submittedAlready = state === '제출 완료'
            const issue = documentIssue(key)
            const content = (
              <>
                <span className="shrink-0 text-[#1975ce]">
                  <Icon name={key === 'id' || key === 'police' ? 'file' : 'editFile'} size={20} />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block text-sm leading-snug font-bold break-keep">
                    {documentNames[key]}
                  </span>
                  {!submittedAlready && (
                    <span className="mt-0.5 block text-xs leading-relaxed break-keep text-[#586572]">
                      {issue || documentDescriptions[key]}
                    </span>
                  )}
                </span>
                <span
                  className={`shrink-0 rounded-md px-2 py-1 text-xs font-bold ${statusClass[state]}`}
                >
                  {state}
                </span>
              </>
            )
            return submittedAlready ? (
              <div key={key} className={documentRow}>
                {content}
              </div>
            ) : (
              <button
                key={key}
                type="button"
                onClick={() => open(key)}
                className={`${documentRow} w-full text-left hover:border-[#91bcec] focus-visible:outline-2 focus-visible:outline-[#1975ce]`}
              >
                {content}
                <span className="shrink-0 text-[#68727b]">
                  <Icon name="arrow" size={14} />
                </span>
              </button>
            )
          })}
        </section>
        {api && remoteId !== undefined && !hasPriorSubmission && (
          <section aria-labelledby="application-upload-title" className={`${card} space-y-3`}>
            <div className="space-y-1">
              <h3 id="application-upload-title" className="font-bold text-[#203b57]">신청 서류 첨부</h3>
              <p className={mutedText}>이번 신청에 필요한 서류를 첨부해 주세요.</p>
            </div>
            {extraFiles.map((item) => <div key={item.evidenceFileId} className="flex items-center justify-between gap-2 break-all text-sm">
              <span>{item.originalName}</span>
              <button type="button" className="min-h-11 shrink-0 font-semibold text-[#0864ba]"
                disabled={busy || extraBusy} onClick={() => void changeExtra(() => api.deleteEvidence(remoteId, item.evidenceFileId))}>삭제</button>
            </div>)}
            <label className="block space-y-1 text-sm font-semibold">서류 종류
              <select className={inputStyle} value={extraType} onChange={(event) => setExtraType(event.target.value)}>
                <option value="EVIDENCE">기타 증빙</option>
                <option value="RELIEF_APPLICATION">작성한 피해구제신청서</option>
                <option value="TRANSFER_HISTORY">이체 내역</option>
                <option value="CALL_RECORDING">통화 녹음</option>
              </select>
            </label>
            <input type="file" key={filesChanged} aria-label="신청 서류 파일" className="block w-full text-sm" disabled={extraBusy}
              accept=".jpg,.jpeg,.png,.pdf,.mp3,.wav,.m4a" onChange={(event) => setFile(event.target.files?.[0])} />
            <button type="button" className={secondaryButton} disabled={!file || busy || extraBusy}
              onClick={() => {
                if (!file) return
                void changeExtra(async () => {
                  await api.upload(remoteId, file, file.name, extraType, unsigned.map((procedure) => applicationTypes[procedure]))
                  setFile(undefined)
                })
              }}>{extraBusy ? '처리 중' : '첨부하기'}</button>
            {extraError && <p role="alert" className="text-sm text-[#a23a19]">{extraError}</p>}
          </section>
        )}
        {precheck?.evidences.map((item) => <div key={item.evidenceFileId} className="space-y-1 rounded-xl bg-[#f4f7fa] p-3 text-sm">
          <p className="font-semibold">{item.status === 'CHECKING' ? '서류 사전 점검 중' : item.status === 'BLOCKED' ? '다시 첨부해 주세요'
            : item.status === 'UNAVAILABLE' ? '담당자가 서류를 확인해요' : '서류 확인 결과'}</p>
          {[...item.reasons, ...item.notices].map(({ message }) => <p key={message}>{message}</p>)}
        </div>)}
        <section aria-labelledby="supplement-upload-title" className={`${card} space-y-3`}>
          <div className="space-y-1">
            <h3 id="supplement-upload-title" className="font-bold text-[#203b57]">보완 요청 서류 제출</h3>
            <p className={mutedText}>담당자에게 보완 요청을 받은 경우, 해당 신청에 요청받은 서류를 제출해 주세요.</p>
          </div>
          {unsigned.map((procedure) => (
            <div key={procedure} className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                className={secondaryButton}
                onClick={() => open(`supplement-${procedure}`)}
              >
                {procedure === 'refund' ? '피해구제' : '자율배상'} 보완 서류
              </button>
              {Object.values(documents.supplements[procedure] ?? {}).some((file) => !file) && (
                <span className="text-xs font-bold text-[#a23a19]">서류 보완 필요</span>
              )}
            </div>
          ))}
        </section>
      </div>
    )
  }

  async function changeExtra(action: () => Promise<void>) {
    if (extraBusy || busy) return
    setExtraBusy(true)
    setExtraError('')
    try {
      await action()
      setFilesChanged((value) => value + 1)
    } catch (error) {
      setExtraError(customerApiMessage(error))
    } finally {
      setExtraBusy(false)
    }
  }

  function documentEditor(active: Editor) {
    if (active === 'id' || active === 'police') {
      const file = attachment(active)
      return (
        <section className={`${card} space-y-3`}>
          <p className={mutedText}>{documentDescriptions[active]}</p>
          {!file && (attachments[active] || documents.legacyAttachmentNames?.[active]) && (
            <p className={mutedText}>
              저장한 파일을 이 브라우저에서 찾을 수 없어요. 원본 파일을 다시 첨부해 주세요.
            </p>
          )}
          <AttachmentPicker
            file={file}
            requiredField={{ key: active, label: documentNames[active] }}
            onChange={(file) =>
              setEditingDocuments({ ...documents, attachments: { ...documents.attachments, [active]: file } })
            }
            onRemove={() => {
              const attachments = { ...documents.attachments }
              delete attachments[active]
              setEditingDocuments({ ...documents, attachments })
            }}
          />
        </section>
      )
    }

    if (active === 'supplement-refund' || active === 'supplement-compensation') {
      const procedure = active === 'supplement-refund' ? 'refund' : 'compensation'
      return (
        <section className={`${card} space-y-3`}>
          <h3 className="font-bold">{applicationNames[procedure]}</h3>
          <SupplementEditor
            files={documents.supplements[procedure] ?? {}}
            setupLabel="요청받은 자료"
            selection={{ value: selectedSupplement, onChange: setSelectedSupplement }}
            onChange={(files) => {
              setEditingDocuments({
                ...documents,
                supplements: { ...documents.supplements, [procedure]: files },
              })
            }}
          />
        </section>
      )
    }

    return <FormEditor form={active} model={model} onChange={changeField} revised={documents.values} />
  }

  function review() {
    return (
      <div className="space-y-3">
        {applicationProcedures
          .filter((key) => !submitted[key]
            && (!draft.remote || key === 'refund' || unsigned.includes('compensation')))
          .map((key) => (
            <details key={key} className={card}>
              <summary className="cursor-pointer text-sm font-bold text-[#203b57]">
                {documentNames[key]} · {status(key)}
                {documentIssue(key) && (
                  <span className="mt-1 block text-xs font-normal text-[#a23a19]">{documentIssue(key)}</span>
                )}
              </summary>
              <div className="mt-3 space-y-3">
                <Snapshot sections={model.snapshot(key)} />
                <button type="button" className={secondaryButton} onClick={() => open(key)}>
                  신청서 수정
                </button>
              </div>
            </details>
          ))}
        {requiredAttachmentKeys.map((key) => {
          const file = attachment(key)
          return (
            <section key={key} className={`${card} space-y-2`}>
              <h3 className="text-sm font-bold">{documentNames[key]}</h3>
              {file ? (
                <AttachmentPreview file={file} />
              ) : (
                <p className={mutedText}>{documentDescriptions[key]}</p>
              )}
              <button type="button" className={secondaryButton} onClick={() => open(key)}>
                {file ? '첨부 수정' : '첨부하기'}
              </button>
            </section>
          )
        })}
        {unsigned.map((procedure) => {
          const supplement = Object.entries(documents.supplements[procedure] ?? {})
          if (!supplement.length) return null
          return (
            <section key={procedure} className={`${card} space-y-2`}>
              <h3 className="text-sm font-bold">{applicationNames[procedure]} 보완 서류</h3>
              {supplement.map(([title, file]) =>
                file ? (
                  <AttachmentPreview key={file.id} file={file} />
                ) : (
                  <p key={title} className="text-sm text-[#a23a19]">
                    {title} · 서류 보완 필요
                  </p>
                ),
              )}
              <button
                type="button"
                className={secondaryButton}
                onClick={() => open(`supplement-${procedure}`)}
              >
                보완 서류 수정
              </button>
            </section>
          )
        })}
      </div>
    )
  }

  const footer = editor ? (
    <div className="space-y-2">
      {missingFields.length > 0 && (
        <ul className="flex max-h-[min(20dvh,120px)] flex-wrap gap-x-3 overflow-y-auto overscroll-contain p-1">
          {missingFields.map(({ key, label }) => (
            <li key={key}>
              <button
                type="button"
                className="min-h-9 rounded-sm text-left text-xs font-semibold text-[#a23a19] underline underline-offset-2 focus-visible:outline-2"
                onClick={() => focusMissingField(key)}
              >
                {label}
              </button>
            </li>
          ))}
        </ul>
      )}
      <div className="grid grid-cols-[auto_minmax(0,1fr)] gap-2">
        <button type="button" disabled={busy} className={secondaryButton} onClick={() => saveEditor()}>
          임시 저장
        </button>
        <button
          type="button"
          className={applicationButton}
          disabled={!canSaveEditor}
          onClick={() => {
            if (!canSaveEditor) return
            if (draft.remote && (editor === 'id' || editor === 'police') && !hasPriorSubmission) {
              void saveEditor(origin)
            } else {
              close()
            }
          }}
        >
          저장하기
        </button>
      </div>
    </div>
  ) : step === 10 ? (
    <button
      type="button"
      className={applicationButton}
      disabled={busy || extraBusy || !reviewed || !canPrepare
        || Boolean(draft.remote && agreement !== agreementVersion)}
      onClick={submit}
    >
      {busy ? '제출 확인 중' : '제출'}
    </button>
  ) : (
    <div className="grid grid-cols-[auto_minmax(0,1fr)] gap-2">
      <button type="button" disabled={busy} className={secondaryButton} onClick={() => save()}>
        임시 저장
      </button>
      <button
        type="button"
        className={applicationButton}
        disabled={busy || extraBusy || (draft.remote ? !readyForServerSubmission || (step === 9 && !reviewed) : !readyForSign)}
        onClick={() => {
          update({ step: step + 1 })
        }}
      >
        {step === 8 ? '제출 서류 검토' : draft.remote ? '신청 동의' : '동의 및 서명'}
      </button>
    </div>
  )

  return (
    <ApplicationStepLayout
      step={step}
      screenKey={editor}
      title={draft.remote && step === 10 ? '신청 내용을 확인하고 제출해 주세요' : heading}
      onBack={previous}
      onExit={editor ? exitEditor : () => setModal('exit')}
      footer={footer}
    >
      <div className="space-y-4">
        {editor ? (
          <div ref={editorContent}>{documentEditor(editor)}</div>
        ) : step === 8 ? (
          documentList()
        ) : step === 9 ? (
          review()
        ) : draft.remote ? null : (
          <>
            <button type="button" className={secondaryButton} onClick={() => update({ step: 9 })}>
              서류 다시 검토하기
            </button>
            {unsigned.map((procedure) =>
              canSign(procedure) ? (
                <ProcedureSign
                  key={procedure}
                  procedure={procedure}
                  name={applicant.name}
                  signature={validSignature(procedure)}
                  changed={Boolean(revised[procedure])}
                  onSign={(signature) =>
                    setSignatures({
                      ...signatures,
                      [procedure]: { ...signature, version: version(procedure) },
                    })
                  }
                />
              ) : (
                <section key={procedure} className={`${card} space-y-2`}>
                  <h3 className="font-bold">{applicationNames[procedure]}</h3>
                  <p className={mutedText}>
                    {documentIssue(procedure) || (Object.values(documents.supplements[procedure] ?? {}).some((file) => !file)
                      ? '서류 보완 필요'
                      : '필수 서류를 작성하거나 첨부해 주세요.')}
                  </p>
                  <button type="button" className={secondaryButton} onClick={() => update({ step: 8 })}>
                    서류 준비로 돌아가기
                  </button>
                </section>
              ),
            )}
          </>
        )}
        {!editor && (step === 10 || (step === 9 && draft.remote)) && pdfInput && !reviewed && (
          currentPdfState && 'error' in currentPdfState ? (
            <div className="space-y-2">
              <p role="alert" className="text-sm text-[#a23a19]">{currentPdfState.error}</p>
              <button type="button" className={secondaryButton} onClick={() => setPdfAttempt((attempt) => attempt + 1)}>
                다시 시도
              </button>
            </div>
          ) : (
            <p role="status" className={mutedText}>제출할 PDF를 불러오는 중이에요.</p>
          )
        )}
        {!editor && step === 10 && (
          <section className={`${card} space-y-3`}>
            <h3 className="font-bold">제출할 PDF 확인</h3>
            {unsigned.map((procedure) => (
              <ReviewedPdfActions key={procedure} procedure={procedure} file={reviewed?.files[procedure]} />
            ))}
            {draft.remote && precheck?.evidences.map((item) => (
              item.status === 'CHECKING' || item.status === 'BLOCKED' || item.status === 'UNAVAILABLE'
                ? <p key={item.evidenceFileId} role="status" className={mutedText}>
                  {item.reasons[0]?.message ?? (item.status === 'CHECKING' ? '첨부 서류를 사전 점검하고 있어요.' : '담당자가 서류를 확인해요.')}
                </p>
                : null
            ))}
          </section>
        )}
        {!editor && step === 10 && draft.remote && (
          <label className="flex items-start gap-3 rounded-xl border border-[#d9dee4] p-4 text-sm leading-relaxed">
            <input type="checkbox" className={checkbox}
              checked={agreement === agreementVersion} disabled={!reviewed || busy}
              onChange={(event) => setAgreement(event.target.checked ? agreementVersion : '')} />
            <span>{submissionConsent}</span>
          </label>
        )}
      </div>
      <Dialog.Root open={editorExit} onOpenChange={setEditorExit}>
        <Dialog.Portal>
          <Dialog.Overlay className="fixed inset-0 z-40 bg-black/45" />
          <Dialog.Content
            aria-describedby={undefined}
            className="fixed top-1/2 left-1/2 z-50 w-[calc(100%-32px)] max-w-[380px] -translate-x-1/2 -translate-y-1/2 space-y-3 rounded-2xl bg-white p-4 shadow-xl"
          >
            <div className="flex items-center justify-between gap-2">
              <Dialog.Title className="text-base font-bold break-keep">작성 중인 내용을 임시저장할까요?</Dialog.Title>
              <Dialog.Close asChild>
                <button type="button" aria-label="닫기" className="grid size-11 shrink-0 place-items-center rounded-lg focus-visible:outline-2">
                  <Icon name="close" size={18} />
                </button>
              </Dialog.Close>
            </div>
            <button type="button" disabled={busy} className={applicationButton} onClick={() => saveEditor(8)}>
              임시저장하고 종료
            </button>
            <button type="button" className={`${secondaryButton} w-full`} onClick={() => close(8, draft.documents)}>
              저장 없이 종료
            </button>
          </Dialog.Content>
        </Dialog.Portal>
      </Dialog.Root>
    </ApplicationStepLayout>
  )
}
