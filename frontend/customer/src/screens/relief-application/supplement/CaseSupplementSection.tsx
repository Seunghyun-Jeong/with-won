import { useRef, useState } from 'react'
import type { Submission } from '@/application'
import { applicationButton } from '../application/ApplicationStepLayout'
import { AttachmentPreview, mutedText, secondaryButton } from '../application/DocumentAttachments'
import { storeAttachment } from '../application/attachmentStore'
import {
  canSubmitSupplement,
  incidentDocument,
  savedSupplement,
  type CaseActivity,
  type CaseEvidence,
  type ReliefCase,
  type SupplementSubmission,
} from '../cases/caseHistory'

const filenameStyle = 'min-h-10 text-left text-sm font-semibold text-[#1264ad] underline underline-offset-2 [overflow-wrap:anywhere] focus-visible:outline-2'

export function submittedSupplementFiles(submission?: Submission): CaseEvidence[] {
  const files = Object.values(submission?.testPackages ?? {}).flatMap((packet) =>
    Object.entries(packet.supplements).flatMap(([title, attachment]) =>
      attachment ? [{ title, name: attachment.name, size: attachment.size, attachment }] : [],
    ),
  )
  return [...new Map(files.map((file) => [file.attachment.id, file])).values()]
}

export function SupplementFiles({ files, onLegacyFile }: {
  files: CaseEvidence[]
  onLegacyFile?: (file: CaseEvidence) => void
}) {
  return files.length ? (
    <ul className="space-y-1">
      {files.map((file, index) => (
        <li key={file.attachment?.id ?? `${file.name}-${index}`}>
          {file.attachment ? (
            <AttachmentPreview file={file.attachment} filenameTrigger />
          ) : (
            <button type="button" className={filenameStyle} onClick={() => onLegacyFile?.(file)}>
              {file.name}
            </button>
          )}
        </li>
      ))}
    </ul>
  ) : <p className={mutedText}>제출한 보완 자료가 없습니다.</p>
}

function PendingSupplement({ title, onSubmit }: {
  title: string
  onSubmit: (record: SupplementSubmission) => boolean
}) {
  const input = useRef<HTMLInputElement>(null)
  const submitting = useRef(false)
  const [file, setFile] = useState<File>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function submit() {
    if (!file || submitting.current) return
    submitting.current = true
    setBusy(true)
    setError('')
    try {
      const attachment = await storeAttachment(file)
      if (onSubmit({
        file: { title, name: attachment.name, size: attachment.size, attachment },
        note: '',
        submittedAt: new Date().toISOString(),
      })) {
        setFile(undefined)
      } else {
        setError('보완 자료를 제출하지 못했어요.')
      }
    } catch (problem) {
      setError(problem instanceof Error ? problem.message : '보완 자료를 제출하지 못했어요.')
    } finally {
      submitting.current = false
      setBusy(false)
    }
  }

  return (
    <div className="space-y-2 border-t border-[#e0e8ef] pt-3">
      <p className="text-sm font-bold">{title}</p>
      <input
        ref={input}
        type="file"
        hidden
        accept=".jpg,.jpeg,.png,.pdf"
        aria-label={title}
        onChange={(event) => {
          const selected = event.currentTarget.files?.[0]
          event.currentTarget.value = ''
          if (selected) {
            setFile(selected)
            setError('')
          }
        }}
      />
      <div className="grid grid-cols-[auto_minmax(0,1fr)] gap-2">
        <button type="button" className={secondaryButton} disabled={busy} onClick={() => input.current?.click()}>
          파일 첨부
        </button>
        <button type="button" className={applicationButton} disabled={!file || busy} onClick={submit}>
          보완 자료 제출
        </button>
      </div>
      {file && <p className={`${mutedText} [overflow-wrap:anywhere]`}>{file.name}</p>}
      {error && <p role="alert" className="text-sm text-[#a23a19]">{error}</p>}
    </div>
  )
}

export function CaseSupplementSection({ item, activity, onSubmit, onLegacyFile }: {
  item: ReliefCase
  activity?: CaseActivity
  onSubmit: (record: SupplementSubmission) => boolean
  onLegacyFile: (file: CaseEvidence) => void
}) {
  const latest = savedSupplement(item, activity)
  const files = [
    ...submittedSupplementFiles(item.submission),
    ...(activity?.previousSupplements ?? []).map(({ file }) => file),
    ...(latest ? [latest.file] : []),
  ]

  return (
    <section aria-label="보완 자료" className="space-y-2 rounded-xl border border-[#e0e8ef] bg-white p-4">
      <h3 className="text-sm font-bold text-[#203b57]">보완 자료</h3>
      <SupplementFiles files={files} onLegacyFile={onLegacyFile} />
      {canSubmitSupplement(item, activity) && (
        <PendingSupplement
          key={item.supplementRequest?.id ?? item.request}
          title={item.supplementRequest?.title ?? incidentDocument}
          onSubmit={onSubmit}
        />
      )}
    </section>
  )
}
