import * as Dialog from '@radix-ui/react-dialog'
import { useEffect, useRef, useState } from 'react'
import { applicationProcedures, store, type Draft, type Procedure, type SaveApplicationDraft } from '@/application'
import { Icon } from '@/components/ui'
import type { ApplicationApplicant } from '@/customerProfile'
import { customerApiMessage, type ApiEvidence, type CustomerApi, type Precheck } from '@/customerApi'
import { applicationTypes } from '@/customerApplication'
import { useNavigation } from '@/navigation'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'
import {
  AttachmentPicker,
  AttachmentPreview,
  inputStyle,
  mutedText,
  secondaryButton,
  SupplementEditor,
} from './DocumentAttachments'
import { FormEditor, Snapshot } from './DocumentForm'
import { awarenessTimeRequired } from './applicationDates'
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
  type SupplementName,
  type TestPackage,
  type TestPackages,
  type TestSignature,
} from './submissionDocuments'

const card = 'rounded-2xl border border-[#e0e8ef] bg-white p-4'
const documentRow =
  'flex min-h-[60px] items-center gap-2.5 rounded-2xl border border-[#e0e8ef] bg-white px-3 py-2.5'
const checklist =
  'flex cursor-pointer items-start gap-2.5 rounded-xl bg-[#f4f7fa] p-3 text-sm font-semibold break-keep'
const checkbox = 'mt-0.5 size-4 shrink-0 accent-[#1975ce]'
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
  onSubmit: (packages: TestPackages, transactionCount: number, total: number) => void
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
  const blockingPrecheck = precheck?.evidences.some(({ status }) => status === 'BLOCKED' || status === 'CHECKING')
  const readyForServerSubmission = Boolean(submissionConsent && unsigned.length && missingAttachments?.length === 0
    && model.ready('refund') && unsigned.every((procedure) => model.canSubmit(procedure)))
  const agreementVersion = draft.remote ? JSON.stringify(unsigned.map(model.packet)) : ''
  const version = (procedure: Procedure) => JSON.stringify(model.packet(procedure))
  const validSignature = (procedure: Procedure) =>
    signatures[procedure]?.version === version(procedure) && canSign(procedure)
      ? signatures[procedure]
      : undefined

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
    const next = { ...documents, values }
    const questionnaireVersion = formModel({ ...draft, documents: next }, applicant).questionnaireVersion
    if (questionnaireVersion !== model.questionnaireVersion) {
      next.questionnaireConfirmed = questionnaireVersion === draft.documents.questionnaireConfirmed
        ? questionnaireVersion
        : undefined
    }
    setEditingDocuments(next)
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
    if (!unsigned.length || busy || (draft.remote && (!readyForServerSubmission || agreement !== agreementVersion))) return
    const packages: TestPackages = {}
    const submittedAt = new Date().toISOString()
    for (const procedure of unsigned) {
      const signature = draft.remote
        ? { name: applicant.name, signedAt: submittedAt, consents: [submissionConsent ?? ''] }
        : validSignature(procedure)
      if (!signature || submitted[procedure]) return
      packages[procedure] = {
        ...model.packet(procedure),
        submittedAt,
        signature: {
          name: signature.name,
          signedAt: signature.signedAt,
          consents: signature.consents,
        },
      } satisfies TestPackage
    }
    onSubmit(packages, model.selected.length, model.totalAmount)
  }

  const documentIssue = (key: DocumentKey) => {
    if (key === 'refund') return model.noticeIssue
    if (key === 'compensation') return model.noticeIssue || model.compensationIssue || model.compensationTimeIssue
    return ''
  }

  const status = (key: DocumentKey) => {
    if (key === 'id' || key === 'police') return attachment(key) ? '준비 완료' : '첨부 필요'
    if (submitted[key === 'questionnaire' ? 'compensation' : key]) return '제출 완료'
    if (documentIssue(key)) return '확인 필요'
    if (!model.ready(key)) return '작성 필요'
    return key === 'questionnaire' && !model.questionnaireReady ? '확인 필요' : '준비 완료'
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
    && (editor !== 'questionnaire' || model.ready('questionnaire'))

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
            || (key !== 'compensation' && key !== 'questionnaire')).map((key) => {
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
                      {key === 'questionnaire' || issue === awarenessTimeRequired
                        ? '이 서류를 제출하지 않으면 자율배상을 신청할 수 없어요.'
                        : issue || documentDescriptions[key]}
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
          <section className="space-y-3 rounded-xl border border-[#e0e8ef] p-4">
            <h3 className="text-sm font-bold">신청 서류 첨부</h3>
            <p className={mutedText}>이번 신청에 필요한 서류를 첨부해 주세요.</p>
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
            <input type="file" key={filesChanged} aria-label="추가 증빙 파일" disabled={extraBusy}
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
        <section className="space-y-2">
          <h3 className="font-bold text-[#203b57]">보완 요청 서류 제출</h3>
          <p className={mutedText}>담당자에게 보완 요청을 받은 경우, 해당 신청에 요청받은 서류를 제출해 주세요.</p>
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
        {(['refund', 'compensation', 'questionnaire'] as const)
          .filter((key) => !submitted[key === 'questionnaire' ? 'compensation' : key]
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
                  {key === 'questionnaire' ? '문진표 확인·수정' : '신청서 수정'}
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
            if (editor === 'questionnaire') {
              close(origin, { ...documents, questionnaireConfirmed: model.questionnaireVersion })
            } else if (draft.remote && (editor === 'id' || editor === 'police') && !hasPriorSubmission) {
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
      disabled={busy || extraBusy || (draft.remote ? !readyForServerSubmission || agreement !== agreementVersion
        : !unsigned.length || !unsigned.every((procedure) => validSignature(procedure)))}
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
        disabled={busy || extraBusy || (draft.remote ? !readyForServerSubmission || Boolean(blockingPrecheck) : !readyForSign)}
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
        ) : draft.remote ? (
          <label className="flex items-start gap-3 rounded-xl border border-[#d9dee4] p-4 text-sm leading-relaxed">
            <input type="checkbox" className={checkbox} disabled={busy}
              checked={agreement === agreementVersion} onChange={(event) => setAgreement(event.target.checked ? agreementVersion : '')} />
            <span>{submissionConsent}</span>
          </label>
        ) : (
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
