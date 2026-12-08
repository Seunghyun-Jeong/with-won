import { useEffect, useRef, useState, type ChangeEvent } from 'react'
import { Icon } from '@/components/ui'
import { loadAttachment, storeAttachment } from './attachmentStore'
import {
  requiredInputMessage,
  supplementNames,
  type Attachment,
  type SupplementName,
  type Supplements,
} from './submissionDocuments'

export const secondaryButton =
  'min-h-11 rounded-xl border border-[#cfdeed] bg-white px-3 py-2 text-sm font-bold text-[#1264ad] hover:bg-[#eef6fe] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0] disabled:opacity-55'
export const mutedText = 'text-sm leading-relaxed break-keep text-[#545d65]'
export const documentRowLayout = 'flex min-h-[60px] items-center gap-2.5 px-3 py-2.5'
export const inputStyle =
  'block min-h-11 w-full min-w-0 rounded-[10px] border border-[#cdd9e4] bg-white px-3 py-2 text-base text-[#23374c] focus:border-[#1975ce] focus:outline-2 focus:outline-[#1975ce] disabled:bg-[#edf1f5] disabled:text-[#68727b]'

export function AttachmentPreview({ file, filenameTrigger = false, initiallyOpen = false }: {
  file: Attachment
  filenameTrigger?: boolean
  initiallyOpen?: boolean
}) {
  const [visible, setVisible] = useState(initiallyOpen)
  const [url, setUrl] = useState('')
  const [missing, setMissing] = useState(false)

  useEffect(() => {
    if (!visible) return
    let active = true
    let objectUrl = ''
    setUrl('')
    setMissing(false)
    loadAttachment(file.id)
      .then((blob) => {
        if (!active) return
        if (blob) {
          objectUrl = URL.createObjectURL(blob)
          setUrl(objectUrl)
        } else setMissing(true)
      })
      .catch(() => {
        if (active) setMissing(true)
      })
    return () => {
      active = false
      if (objectUrl) URL.revokeObjectURL(objectUrl)
    }
  }, [file.id, visible])

  return (
    <div className={filenameTrigger ? 'space-y-2' : 'space-y-2 rounded-xl border border-[#e0e8ef] bg-white p-3'}>
      {filenameTrigger ? (
        <button
          type="button"
          className="min-h-10 text-left text-sm font-semibold text-[#1264ad] underline underline-offset-2 [overflow-wrap:anywhere] focus-visible:outline-2"
          aria-expanded={visible}
          onClick={() => setVisible(!visible)}
        >
          {file.name}
        </button>
      ) : (
        <div className="flex items-center gap-2">
          <span className="shrink-0 text-[#1975ce]">
            <Icon name="file" size={20} />
          </span>
          <div className="min-w-0 flex-1">
            <p className="text-sm font-bold [overflow-wrap:anywhere]">{file.name}</p>
            <p className="text-xs text-[#586572]">{(file.size / 1024 / 1024).toFixed(2)} MB</p>
          </div>
          <button
            type="button"
            className={secondaryButton}
            aria-expanded={visible}
            onClick={() => setVisible(!visible)}
          >
            {visible ? '미리보기 닫기' : '미리보기'}
          </button>
        </div>
      )}
      {visible &&
        (missing ? (
          <p role="alert" className="text-sm text-[#a23a19]">
            이 브라우저에서 파일을 찾을 수 없어요.
          </p>
        ) : !url ? (
          <p role="status" className={mutedText}>
            파일을 불러오는 중이에요.
          </p>
        ) : file.kind === 'image' ? (
          <img
            className="mx-auto max-h-96 max-w-full rounded-md object-contain"
            src={url}
            alt={file.name + ' 미리보기'}
          />
        ) : (
          <div className="space-y-2">
            <iframe
              title={file.name + ' 미리보기'}
              src={url}
              className="h-80 w-full rounded-md border border-[#e0e8ef]"
            />
            <a
              className="text-sm font-bold text-[#1264ad] underline"
              href={url}
              target="_blank"
              rel="noreferrer"
            >
              PDF 새 탭에서 열기
            </a>
          </div>
        ))}
    </div>
  )
}

export function AttachmentPicker({
  file,
  onChange,
  onRemove,
  requiredField,
}: {
  file?: Attachment | null
  onChange: (file: Attachment) => void | boolean
  onRemove?: () => void
  requiredField?: { key: string; label: string }
}) {
  const upload = useRef<HTMLInputElement>(null)
  const active = useRef(true)
  const uploading = useRef(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    active.current = true
    return () => {
      active.current = false
    }
  }, [])

  async function attach(event: ChangeEvent<HTMLInputElement>) {
    const chosen = event.target.files?.[0]
    event.target.value = ''
    if (!chosen || uploading.current) return
    uploading.current = true
    setError('')
    setBusy(true)
    try {
      const next = await storeAttachment(chosen)
      if (active.current && onChange(next) === false) setError('변경 사항을 저장하지 못했어요.')
    } catch (problem) {
      if (active.current)
        setError(problem instanceof Error ? problem.message : '파일을 첨부하지 못했어요.')
    } finally {
      uploading.current = false
      if (active.current) setBusy(false)
    }
  }

  return (
    <div className="space-y-3">
      {file && <AttachmentPreview key={file.id} file={file} />}
      <div data-document-field={requiredField?.key} className="flex flex-wrap gap-2">
        <button
          type="button"
          className={secondaryButton}
          disabled={busy}
          onClick={() => upload.current?.click()}
        >
          {file ? '파일 교체' : '파일 첨부'}
        </button>
        {file && onRemove && (
          <button type="button" className={secondaryButton} disabled={busy} onClick={onRemove}>
            첨부 해제
          </button>
        )}
      </div>
      {requiredField && !file && (
        <p role="alert" className="text-xs leading-relaxed text-[#a23a19]">
          {requiredInputMessage(requiredField.label, '첨부')}
        </p>
      )}
      <input
        ref={upload}
        type="file"
        accept=".jpg,.jpeg,.png,.pdf"
        aria-label="첨부 파일 선택"
        hidden
        onChange={attach}
      />
      <p className="text-xs text-[#586572]">JPG·PNG 10MB, PDF 20MB 이하</p>
      {busy && (
        <p className={mutedText} role="status">
          파일을 저장하는 중이에요.
        </p>
      )}
      {error && (
        <p className="text-sm text-[#a23a19]" role="alert">
          {error}
        </p>
      )}
    </div>
  )
}

export function SupplementEditor({
  files,
  onChange,
  setupLabel,
  selection,
}: {
  files: Supplements
  onChange: (files: Supplements) => void | boolean
  setupLabel: string
  selection?: { value: SupplementName; onChange: (name: SupplementName) => void }
}) {
  const [internalChoice, setInternalChoice] = useState<SupplementName>('진술조서')
  const choice = selection?.value ?? internalChoice
  const setChoice = selection?.onChange ?? setInternalChoice
  return (
    <div className="space-y-3">
      <label className="block space-y-1.5 text-sm font-bold">
        <span>{setupLabel}</span>
        <select
          className={inputStyle}
          value={choice}
          onChange={(event) => setChoice(event.target.value as SupplementName)}
        >
          {supplementNames.map((name) => (
            <option key={name}>{name}</option>
          ))}
        </select>
      </label>
      {choice in files ? (
        <>
          <AttachmentPicker
            key={choice}
            file={files[choice]}
            requiredField={selection && { key: choice, label: choice }}
            onChange={(file) => onChange({ ...files, [choice]: file })}
          />
          <button
            type="button"
            className={secondaryButton}
            onClick={() => {
              const next = { ...files }
              delete next[choice]
              onChange(next)
            }}
          >
            보완 항목 삭제
          </button>
        </>
      ) : (
        <button
          type="button"
          className={secondaryButton}
          onClick={() => onChange({ ...files, [choice]: null })}
        >
          보완 필요로 표시
        </button>
      )}
      <ul className="space-y-2">
        {Object.entries(files).map(([title, file]) => (
          <li key={title} className="text-sm">
            <span className="font-bold">{title}</span>
            <span className={'ml-2 ' + (file ? 'text-[#176b60]' : 'text-[#a23a19]')}>
              {file ? '첨부 완료' : '서류 보완 필요'}
            </span>
          </li>
        ))}
      </ul>
    </div>
  )
}
