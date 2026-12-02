import { useEffect, useState } from 'react'
import type { Procedure } from '@/application'
import { mutedText, secondaryButton } from './DocumentAttachments'
import { loadAttachment, saveAttachmentBlob } from './attachmentStore'
import { documentNames, withWonPdfAllowed, type TestPackage } from './submissionDocuments'

const pendingPdfs = new Map<string, Promise<Blob>>()

async function loadOrCreatePdf(key: string, procedure: Procedure, packet: TestPackage) {
  const saved = await loadAttachment(key).catch(() => undefined)
  if (saved) return saved
  const { createApplicationPdf } = await import('./applicationPdf')
  const pdf = await createApplicationPdf(procedure, packet)
  await saveAttachmentBlob(key, pdf).catch(() => undefined)
  return pdf
}

function submittedPdf(key: string, procedure: Procedure, packet: TestPackage) {
  const pending = pendingPdfs.get(key)
  if (pending) return pending
  const preparation = loadOrCreatePdf(key, procedure, packet).finally(() => pendingPdfs.delete(key))
  pendingPdfs.set(key, preparation)
  return preparation
}

type Props = { procedure: Procedure; packet: TestPackage; receiptNumber?: string }

export function ApplicationPdfActions({ procedure, packet, receiptNumber }: Props) {
  const title = procedure === 'refund' ? documentNames.refund : '책임분담 신청서 및 문진표'

  return (
    <section className="space-y-2 rounded-xl border border-[#e0e8ef] p-3" aria-label={`${title} PDF`}>
      <h4 className="text-sm font-bold text-[#203b57]">{title} PDF</h4>
      {procedure === 'refund' || withWonPdfAllowed(packet) ? (
        <PdfLinks procedure={procedure} packet={packet} receiptNumber={receiptNumber} title={title} />
      ) : (
        <p className={mutedText}>제3자 무단 이체용 PDF는 문진표의 직접 실행과 승인 항목이 모두 ‘아니오’일 때 제공돼요.</p>
      )}
    </section>
  )
}

function PdfLinks({ procedure, packet, receiptNumber, title }: Props & { title: string }) {
  const key = JSON.stringify(['application-pdf', receiptNumber, procedure, packet.submittedAt, packet.signature.signedAt])
  const [source, setSource] = useState<{ key: string; url?: string }>()
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let active = true
    let url: string | undefined
    setSource(undefined)
    void submittedPdf(key, procedure, packet).then(
      (blob) => {
        if (!active) return
        url = URL.createObjectURL(blob)
        setSource({ key, url })
      },
      () => {
        if (active) setSource({ key })
      },
    )
    return () => {
      active = false
      if (url) URL.revokeObjectURL(url)
    }
  }, [key, procedure, packet, attempt])

  if (source?.key !== key) return <p className={mutedText} role="status">PDF 준비 중</p>
  if (!source.url) {
    return (
      <div className="space-y-2">
        <p role="alert" className="text-sm text-[#a23a19]">PDF를 불러오지 못했어요.</p>
        <button type="button" className={secondaryButton} onClick={() => {
          setAttempt((value) => value + 1)
        }}>
          다시 시도
        </button>
      </div>
    )
  }

  const linkStyle = `${secondaryButton} inline-flex items-center`
  return (
    <div className="flex flex-wrap gap-2">
      <a href={source.url} download={`${title}.pdf`} className={linkStyle}>PDF 다운로드</a>
      <a href={source.url} target="_blank" rel="noreferrer" className={linkStyle}>PDF 열기</a>
    </div>
  )
}
