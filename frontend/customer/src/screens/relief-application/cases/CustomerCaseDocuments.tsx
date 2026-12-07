import { useEffect, useState, type ReactNode } from 'react'
import { customerApiMessage, type ApiEvidence, type ApiFormVersion, type ApiIncidentDetail, type CustomerApi } from '@/customerApi'
import { procedureFor } from '@/customerApplication'
import { ReviewedPdfActions } from '../application/DocumentSubmissionFlow'
import { isGeneratedApplication, submittedEvidencePacket } from '../application/evidenceApplication'
import { documentNames } from '../application/submissionDocuments'
import { caseDate, caseTimestamp, type ReliefCase } from './caseHistory'
import { evidenceTitle, formInfo } from './customerCaseHistory'
import { CaseFacts, HistoryButton, HistoryFacts, HistoryLayout, HistoryLink, HistoryNotice, historyCard, historyCopy, historySecondary, historySubheading } from './HistoryLayout'

export function isApplicationPdf(file: ApiEvidence) {
  return file.documentType === 'RELIEF_APPLICATION' || isGeneratedApplication(file.originalName)
}

export function formTitle(detail: ApiIncidentDetail, form: ApiFormVersion) {
  if (form.versionType === 'CONFIRMED') return '확정 신청서'
  const application = detail.applications.find(({ applicationId }) => applicationId === form.applicationId)
  return procedureFor(application?.applicationType ?? '') === 'compensation' ? '자율배상 신청서' : '피해구제 신청서'
}

export function isCompensationPdf(file: ApiEvidence) {
  return file.mimeType === 'application/pdf' && /^책임분담신청서(?:와문진표)?-[0-9a-f]{16}\.pdf$/.test(file.originalName ?? '')
}

export function SubmittedCompensationPdf({ api, detail, file }: { api: CustomerApi; detail: ApiIncidentDetail; file?: ApiEvidence }) {
  const application = detail.applications.find(({ applicationType }) => applicationType === 'COMPENSATION')
  const form = detail.applicationFormVersions
    .filter(({ applicationId, versionType }) => applicationId === application?.applicationId &&
      (versionType === 'SUBMITTED' || versionType === 'CONFIRMED'))
    .sort((left, right) => right.versionNo - left.versionNo)[0]
  const data = form && formInfo(form)
  const packet = submittedEvidencePacket(data, caseTimestamp(detail.submittedAt))
  const loadFile = packet ? async () => {
    const { createApplicationPdf } = await import('../application/applicationPdf')
    return createApplicationPdf('compensation', packet)
  } : file ? () => api.download(detail.incidentId, file.evidenceFileId) : undefined

  const filename = (packet ? undefined : file?.originalName) ?? `${documentNames.compensation}.pdf`
  return loadFile && <ReviewedPdfActions key={form?.formVersionId ?? file?.evidenceFileId}
    procedure="compensation" loadFile={loadFile} caseDocument={{ filename }} />
}

export function CustomerCaseMaterials({ item, detail, files, onFile, onForm, onBack, onRequests, upload, feedback }: {
  item: ReliefCase
  detail: ApiIncidentDetail
  files: ApiEvidence[]
  onFile: (file: ApiEvidence) => void
  onForm: (form: ApiFormVersion) => void
  onBack: () => void
  onRequests: () => void
  upload?: ReactNode
  feedback?: ReactNode
}) {
  const forms = detail.applicationFormVersions.filter(({ versionType }) => ['SUBMITTED', 'CONFIRMED'].includes(versionType))
  const hasCompensationForm = forms.some((form) => form.versionType === 'SUBMITTED' &&
    detail.applications.some(({ applicationId, applicationType }) =>
      applicationId === form.applicationId && applicationType === 'COMPENSATION'))
  const applicationFiles = files.filter((file) => isApplicationPdf(file) &&
    !(hasCompensationForm && file.originalName?.startsWith('책임분담신청서와문진표-')))
  const evidenceFiles = files.filter((file) => !isApplicationPdf(file))
  return (
    <HistoryLayout title="제출 서류 확인" heading="제출한 신청서 및 서류"
      description="접수 당시의 신청서와 추가로 제출한 자료를 확인해 주세요."
      onBack={onBack} footer={<HistoryButton onClick={onBack}>확인</HistoryButton>}>
      {feedback}
      <CaseFacts item={item} />
      <section aria-label="신청서" className="space-y-2.5">
        <h3 className={historySubheading}>신청서</h3>
        {applicationFiles.map((file) => (
          <HistoryLink key={file.evidenceFileId} title={evidenceTitle(file)}
            detail={isGeneratedApplication(file.originalName) ? `최초 제출 · ${caseDate(item.submittedAt)}` : file.originalName ?? '첨부 원본'}
            onClick={() => onFile(file)} />
        ))}
        {forms.map((form) => (
          <HistoryLink key={form.formVersionId} title={formTitle(detail, form)}
            detail={`${form.versionType === 'CONFIRMED' ? '확정본' : '작성 내용'} · 버전 ${form.versionNo}`}
            onClick={() => onForm(form)} />
        ))}
        {!applicationFiles.length && !forms.length && <p className={historyCopy}>확인할 수 있는 신청서가 없어요.</p>}
      </section>
      <section aria-label="증빙 서류" className="space-y-2.5">
        <h3 className={historySubheading}>증빙 서류</h3>
        {evidenceFiles.map((file) => (
          <HistoryLink key={file.evidenceFileId} title={file.originalName || evidenceTitle(file)}
            detail={evidenceTitle(file)} action="확인" onClick={() => onFile(file)} />
        ))}
        {!evidenceFiles.length && <p className={historyCopy}>확인할 수 있는 증빙 서류가 없어요.</p>}
      </section>
      {upload}
      {detail.supplementRequests.some(({ status }) => status === 'RESPONDED') && (
        <section aria-label="추가 제출 자료" className="space-y-2.5">
          <h3 className={historySubheading}>추가 제출 자료</h3>
          <HistoryLink title="보완 제출 자료" detail="제출 이력" onClick={onRequests} />
        </section>
      )}
      <HistoryNotice title="제출한 자료는 읽기 전용이에요.">접수 당시의 제출 내역이 표시돼요.</HistoryNotice>
    </HistoryLayout>
  )
}

export function CustomerCaseForm({ detail, form, onBack }: { detail: ApiIncidentDetail; form: ApiFormVersion; onBack: () => void }) {
  const data = formInfo(form)
  const confirmed = form.versionType === 'CONFIRMED'
  const compensation = detail.applications.some(({ applicationId, applicationType }) =>
    applicationId === form.applicationId && applicationType === 'COMPENSATION')
  const packet = compensation && form.versionType === 'SUBMITTED' ? submittedEvidencePacket(data, caseTimestamp(detail.submittedAt)) : undefined
  return (
    <HistoryLayout title={confirmed ? '확정 신청서 확인' : '제출한 신청서'} heading={formTitle(detail, form)}
      description={`${detail.incidentNumber} · ${confirmed ? '확정본' : `${caseDate(detail.submittedAt)} 제출`}`}
      onBack={onBack} footer={<HistoryButton onClick={onBack}>확인</HistoryButton>}>
      {data ? (
        <div className={`${historyCard} space-y-4`}>
          <HistoryFacts rows={[
            ['신청인', data.applicant?.name || '미등록'],
            ['주소', data.applicant?.address || '미등록'],
            ['휴대폰번호', data.applicant?.phone || '미등록'],
            ['이메일', data.applicant?.email || '미등록'],
            ['문서 버전', form.versionNo],
          ]} />
          <div className="border-t border-[#e6edf3] pt-3">
            <h3 className={historySubheading}>피해 경위</h3>
            <p className={`mt-2 whitespace-pre-wrap [overflow-wrap:anywhere] ${historyCopy}`}>
              {data.applicationReason || '기록된 내용이 없어요.'}
            </p>
          </div>
        </div>
      ) : <p className={historyCopy}>신청서 데이터를 읽을 수 없어요.</p>}
      {packet && <ReviewedPdfActions key={form.formVersionId} procedure="compensation" loadFile={async () => {
        const { createApplicationPdf } = await import('../application/applicationPdf')
        return createApplicationPdf('compensation', packet)
      }} />}
      <HistoryNotice title={confirmed ? '은행 확정본' : '접수 당시 제출본'}>
        {confirmed ? '은행이 확정한 신청서 내용이에요.' : '신청서를 제출했을 때의 내용이에요.'}
      </HistoryNotice>
    </HistoryLayout>
  )
}

type EvidencePreviewProps = {
  api: CustomerApi
  incidentId: number
  file: ApiEvidence
}

function decodeEvidenceText(bytes: Uint8Array) {
  const [first, second] = bytes
  const encodings = first === 0xff && second === 0xfe ? ['utf-16le']
    : first === 0xfe && second === 0xff ? ['utf-16be']
      : ['utf-8', 'euc-kr']
  for (const encoding of encodings) {
    try {
      return new TextDecoder(encoding, { fatal: true }).decode(bytes)
    } catch {
      // KakaoTalk exports can use UTF-8 or the Windows Korean code page.
    }
  }
  return null
}

export function CustomerEvidenceScreen({ api, incidentId, file, onBack }: EvidencePreviewProps & { onBack: () => void }) {
  const title = evidenceTitle(file)
  return (
    <HistoryLayout title="제출 서류 확인" heading={title} description={file.originalName ?? undefined}
      onBack={onBack} footer={<HistoryButton onClick={onBack}>확인</HistoryButton>}>
      <CustomerEvidencePreview api={api} incidentId={incidentId} file={file} title={title} />
    </HistoryLayout>
  )
}

export function CustomerEvidencePreview({ api, incidentId, file, title }: EvidencePreviewProps & { title: string }) {
  const [source, setSource] = useState<{ url: string; type: string; text?: string | null }>()
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    let active = true
    let url: string | undefined
    const controller = new AbortController()
    void api.download(incidentId, file.evidenceFileId, controller.signal).then(async (blob) => {
      if (!active) return
      const type = file.mimeType || blob.type
      const isText = type.startsWith('text/plain') || /\.txt$/i.test(file.originalName ?? '')
      const text = isText ? decodeEvidenceText(new Uint8Array(await blob.arrayBuffer())) : undefined
      if (!active) return
      url = URL.createObjectURL(blob)
      setSource({ url, type, text })
    }).catch((error: unknown) => {
      if (active) setError(customerApiMessage(error))
    })
    return () => { active = false; controller.abort(); if (url) URL.revokeObjectURL(url) }
  }, [api, incidentId, file, attempt])

  if (error) return (
    <div className={`${historyCard} space-y-2`} role="alert">
      <p>{error}</p>
      <button type="button" className={historySecondary} onClick={() => { setError(''); setAttempt((value) => value + 1) }}>다시 조회</button>
    </div>
  )
  if (!source) return <p role="status" className={historyCopy}>첨부 파일을 불러오고 있어요.</p>

  const isPdf = source.type === 'application/pdf'
  return (
    <div className="space-y-3">
      {source.text === null ? (
        <p className={historyCopy}>텍스트 형식을 읽을 수 없어요. 원본 파일을 다운로드할 수 있어요.</p>
      ) : source.text !== undefined ? (
        <pre tabIndex={0} aria-label={`${title} 텍스트 미리보기`}
          className="max-h-[55dvh] overflow-auto rounded-lg border border-[#e0e8ef] bg-[#f8fafc] p-3 font-sans text-sm leading-relaxed whitespace-pre-wrap text-[#203b57] [overflow-wrap:anywhere]">
          {source.text}
        </pre>
      ) : isPdf ? (
        <iframe title={`${title} PDF 미리보기`} src={source.url} className="h-[55dvh] w-full rounded-lg border border-[#e0e8ef]" />
      ) : source.type.startsWith('image/') ? (
        <img alt={`${title} 미리보기`} src={source.url} className="mx-auto max-h-[55dvh] max-w-full rounded-lg object-contain" />
      ) : source.type.startsWith('audio/') ? <audio controls src={source.url} className="w-full" /> :
        <p className={historyCopy}>이 파일은 다운로드해서 열 수 있어요.</p>}
      <div className="flex flex-wrap gap-3">
        <a className="min-h-11 font-bold text-[#0864ba] underline" href={source.url}
          download={file.originalName ?? title}>{isPdf ? 'PDF 다운로드' : '파일 다운로드'}</a>
        {isPdf && (
          <a className="min-h-11 font-bold text-[#0864ba] underline" href={source.url}
            target="_blank" rel="noreferrer">새 탭에서 열기</a>
        )}
      </div>
    </div>
  )
}
