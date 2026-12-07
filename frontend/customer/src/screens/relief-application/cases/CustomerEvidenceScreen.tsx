import { useEffect, useState } from 'react'
import { customerApiMessage, type ApiEvidence, type CustomerApi } from '@/customerApi'
import { HistoryButton, HistoryLayout, historyCard, historyCopy, historySecondary } from './HistoryLayout'

export function CustomerEvidenceScreen({ api, incidentId, file, title = file.originalName ?? '제출 서류', onBack }: {
  api: CustomerApi; incidentId: number; file: ApiEvidence; title?: string; onBack: () => void
}) {
  const [source, setSource] = useState<{ url: string; type: string }>()
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    let active = true
    let url: string | undefined
    const controller = new AbortController()
    void api.download(incidentId, file.evidenceFileId, controller.signal).then((blob) => {
      if (!active) return
      url = URL.createObjectURL(blob)
      setSource({ url, type: file.mimeType || blob.type })
    }).catch((error: unknown) => {
      if (active) setError(customerApiMessage(error))
    })
    return () => { active = false; controller.abort(); if (url) URL.revokeObjectURL(url) }
  }, [api, incidentId, file, attempt])

  return (
    <HistoryLayout title="제출 서류 확인" heading={title} description={title === file.originalName ? undefined : file.originalName ?? undefined}
      onBack={onBack} footer={<HistoryButton onClick={onBack}>확인</HistoryButton>}>
      {error ? (
        <div className={`${historyCard} space-y-2`} role="alert">
          <p>{error}</p>
          <button type="button" className={historySecondary} onClick={() => { setError(''); setAttempt((value) => value + 1) }}>다시 조회</button>
        </div>
      ) : source ? (
        <div className="space-y-3">
          {source.type === 'application/pdf' ? (
            <iframe title={`${title} PDF 미리보기`} src={source.url} className="h-[55dvh] w-full rounded-lg border border-[#e0e8ef]" />
          ) : source.type.startsWith('image/') ? (
            <img alt={`${title} 미리보기`} src={source.url} className="mx-auto max-w-full rounded-lg" />
          ) : source.type.startsWith('audio/') ? <audio controls src={source.url} className="w-full" /> :
            source.type.startsWith('text/plain') ? (
              <iframe title={`${title} 텍스트 미리보기`} sandbox="" src={source.url}
                className="h-[55dvh] w-full rounded-lg border border-[#e0e8ef]" />
            ) : null}
          <div className="flex flex-wrap gap-3">
            <a className="min-h-11 font-bold text-[#0864ba] underline" href={source.url}
              download={file.originalName ?? title}>{source.type === 'application/pdf' ? 'PDF 다운로드' : '파일 다운로드'}</a>
            {source.type === 'application/pdf' && (
              <a className="min-h-11 font-bold text-[#0864ba] underline" href={source.url}
                target="_blank" rel="noreferrer">새 탭에서 열기</a>
            )}
          </div>
        </div>
      ) : <p role="status" className={historyCopy}>제출 서류를 불러오고 있어요.</p>}
    </HistoryLayout>
  )
}
