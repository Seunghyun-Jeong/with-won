import { useEffect, useRef, useState } from 'react'
import { won, type Draft, type SaveApplicationDraft } from '@/application'
import { customerApiMessage, type ApiEvidence, type CustomerApi } from '@/customerApi'
import { applicationTypes } from '@/customerApplication'
import { useNavigation } from '@/navigation'
import { CustomerEvidenceScreen } from '../cases/CustomerEvidenceScreen'
import { compensationDateIssue } from './applicationDates'
import { ApplicationStepLayout, applicationButton } from './ApplicationStepLayout'
import { secondaryButton } from './DocumentAttachments'
import { ReviewedPdfActions } from './ReviewedPdfActions'
import { evidenceApplicationSteps, evidenceNarrative, evidencePacket, isGeneratedApplication, type EvidenceAnswer } from './evidenceApplication'
import { questionnaireAnswers, questionnaireQuestions, type ReviewedPdfs, type TestPackage, type TestPackages } from './submissionDocuments'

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
const answerOptions = Object.entries(questionnaireAnswers) as [EvidenceAnswer, string][]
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
  const { back, setModal } = useNavigation()
  const incidentId = draft.remote!.incidentId
  const [files, setFiles] = useState<ApiEvidence[]>()
  const [review, setReview] = useState<Review>()
  const [previewFile, setPreviewFile] = useState<ApiEvidence>()
  const [working, setWorking] = useState('')
  const [error, setError] = useState('')
  const [reload, setReload] = useState(0)
  const action = useRef(false)
  const disabled = Boolean(working || busy)
  const source = draft.extractedApplication
  const answers = draft.evidenceQuestionnaire ?? {}
  const reviewing = draft.step === 5 && Boolean(review)
  const answering = Boolean(source) && !reviewing
  const hasTransfers = Boolean(source?.relief && source.compensationTransfers.length)
  const canPreparePdf = hasTransfers && questionnaireQuestions.every(([key]) => answers[key])
    && answers.executed === 'NO' && answers.approved === 'NO'
  const incompatibleAnswer = (answers.executed && answers.executed !== 'NO') || (answers.approved && answers.approved !== 'NO')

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
      update({ step: 4, extractedApplication })
    })
  }

  function preparePdf() {
    if (!consent || !source || !canPreparePdf) return
    void run('답변을 반영한 PDF를 만들고 있어요.', async () => {
      const packet = evidencePacket(source, answers, consent)
      const { createApplicationPdf } = await import('./applicationPdf')
      const pdf = await createApplicationPdf('compensation', packet, true)
      setReview({ packet, pdf })
      update({ step: 5 })
    })
  }

  function editFiles() {
    setReview(undefined)
    setError('')
    update({ step: 3, extractedApplication: undefined })
  }

  function editAnswers() {
    setReview(undefined)
    setError('')
    update({ step: 4 })
  }

  if (previewFile) {
    return <CustomerEvidenceScreen api={api} incidentId={incidentId} file={previewFile} onBack={() => setPreviewFile(undefined)} />
  }

  const missing = groups.filter((group) => 'required' in group && !files?.some((file) => file.documentType === group.type))
  const transfers = source?.relief?.transfers ?? []
  const total = transfers.reduce((sum, item) => sum + item.amount, 0)
  const dateIssue = source ? compensationDateIssue(
    source.compensationTransfers.map(({ at }) => at.slice(0, 10)).filter(Boolean).sort()[0] ?? '',
    source.recognizedAt.slice(0, 10),
  ) : ''
  const missingSubmitValues = source && (!source.relief?.refundAccount || !evidenceNarrative(source))
  const canSubmit = source && !missingSubmitValues && !dateIssue && review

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
    <ApplicationStepLayout step={reviewing ? 5 : answering ? 4 : 3} totalSteps={evidenceApplicationSteps}
      title={reviewing ? '신청 내용을 확인해 주세요' : answering ? '비대면 금융사고 문진표' : '신청에 필요한 서류를 올려 주세요'}
      onBack={disabled ? undefined : reviewing ? editAnswers : answering ? editFiles : back}
      onExit={disabled ? undefined : () => setModal('exit')}
      footer={reviewing ? (
        <button className={applicationButton} type="button" disabled={disabled || !canSubmit}
          onClick={() => {
            if (canSubmit) onSubmit({ compensation: canSubmit.packet }, transfers.length, total, { compensation: canSubmit.pdf })
          }}>동의하고 제출</button>
      ) : answering && !hasTransfers ? (
        <button className={applicationButton} type="button" disabled={disabled} onClick={editFiles}>첨부 서류 확인하기</button>
      ) : (
        <div className="grid grid-cols-[auto_minmax(0,1fr)] gap-2.5">
          <button className={secondaryButton} type="button" disabled={disabled} onClick={() => void save()}>임시 저장</button>
          <button className={applicationButton} type="button"
            disabled={disabled || !consent || (answering ? !canPreparePdf : !files || Boolean(missing.length))}
            onClick={answering ? preparePdf : readFiles}>{answering ? '신청서 PDF 만들기' : '문진표 답변하기'}</button>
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
            {review?.pdf && <ReviewedPdfActions file={review.pdf} />}
            {source.relief && <section className={card}>
              <h3 className="font-bold">서류에서 읽은 내용</h3>
              <p className={copy}>{source.relief.name} · 피해구제 거래 {transfers.length}건 · {won(total)}</p>
              <p className={copy}>책임분담 대상 거래 {source.compensationTransfers.length}건 · {won(source.compensationTransfers.reduce((sum, item) => sum + item.amount, 0))}</p>
            </section>}
            {(source.warnings.length > 0 || dateIssue || (review?.pdf && missingSubmitValues)) && <section className={card} aria-label="서류 확인 안내">
              {source.warnings.map((warning) => <p key={warning} className={copy}>{warning}</p>)}
              {review?.pdf && missingSubmitValues && <p className={copy}>제출하려면 환급 계좌와 피해 경위가 보이는 피해구제신청서를 올려 주세요.</p>}
              {dateIssue && <p className={copy}>{dateIssue}</p>}
            </section>}
            <section className={card}>
              <h3 className="font-bold">올린 원본 파일</h3>
              {originals(files ?? [])}
              <div className="flex flex-wrap gap-2">
                <button type="button" className={secondaryButton} disabled={disabled} onClick={editAnswers}>문진표 답변 수정</button>
                <button type="button" className={secondaryButton} disabled={disabled} onClick={editFiles}>서류 다시 올리기</button>
              </div>
            </section>
            {canSubmit && <p className={`${card} ${copy}`}>{consent}</p>}
          </>
        ) : answering && source ? (
          <>
            {hasTransfers && <section className={card}>
              <h3 className="font-bold">책임분담 대상 거래</h3>
              <ul className={`space-y-1 ${copy}`}>
                {source.compensationTransfers.map(({ at, bank, account, amount }, index) => (
                  <li key={index}>{[at.replace('T', ' '), bank, account, won(amount)].filter(Boolean).join(' · ')}</li>
                ))}
              </ul>
              <p className={copy}>위 거래에 대해 각 문항에서 해당하는 답변을 하나씩 선택해 주세요.</p>
            </section>}
            {!hasTransfers && <section className={card} role="status">
              {source.warnings.map((warning) => <p key={warning} className={copy}>{warning}</p>)}
            </section>}
            {hasTransfers && questionnaireQuestions.map(([key, question]) => (
              <div key={key} className={card}>
                <fieldset disabled={disabled}>
                  <legend className="mb-3 text-sm font-bold break-keep text-[#203b57]">{question}</legend>
                  <div className="grid grid-cols-4 gap-1.5">
                    {answerOptions.map(([value, label]) => (
                      <label key={value}
                        className="flex min-h-11 cursor-pointer items-center justify-center rounded-lg border border-[#cfdeed] px-1 text-center text-sm font-semibold break-keep text-[#203b57] focus-within:outline-2 focus-within:outline-[#1975ce] has-checked:border-[#1975ce] has-checked:bg-[#edf5fd] has-checked:text-[#1264ad] has-disabled:opacity-55">
                        <input type="radio" name={`evidence-question-${key}`} value={value} className="sr-only"
                          checked={answers[key] === value} onChange={() => update({ evidenceQuestionnaire: { ...answers, [key]: value } })} />
                        {label}
                      </label>
                    ))}
                  </div>
                </fieldset>
                {key === 'approved' && incompatibleAnswer && (
                  <p role="status" className="mt-2 text-sm break-keep text-[#a23a19]">
                    제3자 무단 이체용 PDF는 해당 거래를 직접 실행하거나 승인한 사실이 없다고 답한 경우에 만들 수 있어요.
                  </p>
                )}
              </div>
            ))}
          </>
        ) : files ? (
          <>
            <p className={copy}>피해구제신청서와 사건사고사실확인원에서 신청서 정보를 가져와요. 문진표는 화면에서 답변을 선택해 주세요.</p>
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
