import { useEffect, useRef, useState } from 'react'
import type { PDFDocumentLoadingTask, PDFDocumentProxy, RenderTask } from 'pdfjs-dist'
import workerUrl from 'pdfjs-dist/legacy/build/pdf.worker.min.mjs?worker&url'
import { mutedText } from './DocumentAttachments'

function PdfPage({ pdf, pageNumber }: { pdf: PDFDocumentProxy; pageNumber: number }) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const [status, setStatus] = useState<'loading' | 'ready' | 'error'>('loading')

  useEffect(() => {
    let active = true
    let rendering: RenderTask | undefined

    void pdf.getPage(pageNumber).then(async (page) => {
      const canvas = canvasRef.current
      if (!active || !canvas) return
      const original = page.getViewport({ scale: 1 })
      const scale = Math.min(2, 1600 / Math.max(original.width, original.height))
      const viewport = page.getViewport({ scale })
      canvas.width = Math.ceil(viewport.width)
      canvas.height = Math.ceil(viewport.height)
      rendering = page.render({ canvas, viewport })
      await rendering.promise
      page.cleanup()
      if (active) setStatus('ready')
    }).catch(() => {
      if (active) setStatus('error')
    })

    return () => {
      active = false
      rendering?.cancel()
    }
  }, [pageNumber, pdf])

  return (
    <div className="flex h-full w-full min-w-0 snap-start items-center justify-center">
      <canvas ref={canvasRef} hidden={status !== 'ready'} role="img" aria-label={`${pageNumber}페이지`}
        className="h-auto max-h-full w-auto max-w-full object-contain" />
      {status === 'loading' && <p className={mutedText} role="status">PDF 준비 중</p>}
      {status === 'error' && <p className={mutedText} role="alert">이 페이지를 표시하지 못했어요.</p>}
    </div>
  )
}

export function ResponsivePdfPreview({ file, title }: { file: Blob; title: string }) {
  const [loaded, setLoaded] = useState<{ file: Blob; pdf?: PDFDocumentProxy }>()

  useEffect(() => {
    let active = true
    let task: PDFDocumentLoadingTask | undefined

    void Promise.all([file.arrayBuffer(), import('pdfjs-dist/legacy/build/pdf.mjs')]).then(async ([data, renderer]) => {
      if (!active) return
      renderer.GlobalWorkerOptions.workerSrc = workerUrl
      task = renderer.getDocument({ data })
      const pdf = await task.promise
      if (active) setLoaded({ file, pdf })
    }).catch(() => {
      if (active) setLoaded({ file })
    })

    return () => {
      active = false
      void task?.destroy().catch(() => undefined)
    }
  }, [file])

  if (loaded?.file !== file) return <p className={mutedText} role="status">PDF 준비 중</p>
  const pdf = loaded.pdf
  if (!pdf) return <p className={mutedText} role="alert">PDF를 열지 못했어요.</p>

  return (
    <div role="region" aria-label={`${title} PDF 미리보기`} tabIndex={0}
      className="min-h-0 min-w-0 flex-1 snap-y snap-proximity overflow-x-hidden overflow-y-auto overscroll-contain rounded-lg border border-[#e0e8ef] bg-[#f4f7fb]">
      {Array.from({ length: pdf.numPages }, (_, index) => (
        <PdfPage key={index + 1} pdf={pdf} pageNumber={index + 1} />
      ))}
    </div>
  )
}
