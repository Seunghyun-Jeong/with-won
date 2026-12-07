import { useEffect, useRef, useState } from 'react'
import type { PDFDocumentLoadingTask, PDFDocumentProxy, RenderTask } from 'pdfjs-dist'
import workerUrl from 'pdfjs-dist/legacy/build/pdf.worker.min.mjs?worker&url'
import { mutedText, secondaryButton } from './DocumentAttachments'

const minZoom = 50
const maxZoom = 300
const zoomStep = 25

function PdfPage({ pdf, pageNumber, zoom }: { pdf: PDFDocumentProxy; pageNumber: number; zoom: number }) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const [ratio, setRatio] = useState<number | 'error'>()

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
      if (active) setRatio(canvas.width / canvas.height)
    }).catch(() => {
      if (active) setRatio('error')
    })

    return () => {
      active = false
      rendering?.cancel()
    }
  }, [pageNumber, pdf])

  const width = typeof ratio === 'number' ? `min(${zoom}cqw, ${zoom * ratio}cqh)` : undefined
  const height = typeof ratio === 'number' ? `min(${zoom / ratio}cqw, ${zoom}cqh)` : undefined

  return (
    <div className="flex h-full w-full snap-start items-center justify-center" style={{ minWidth: width, minHeight: height }}>
      <canvas ref={canvasRef} hidden={!width || !height} role="img" aria-label={`${pageNumber}페이지`}
        className="shrink-0" style={{ width, height }} />
      {!ratio && <p className={mutedText} role="status">PDF 준비 중</p>}
      {ratio === 'error' && <p className={mutedText} role="alert">이 페이지를 표시하지 못했어요.</p>}
    </div>
  )
}

export function ResponsivePdfPreview({ file, title, zoomable = false }: { file: Blob; title: string; zoomable?: boolean }) {
  const [loaded, setLoaded] = useState<{ file: Blob; pdf?: PDFDocumentProxy }>()
  const [zoom, setZoom] = useState(100)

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
    <>
      {zoomable && <div role="group" aria-label="PDF 크기 조절" className="flex shrink-0 items-center justify-end gap-2">
        <button type="button" aria-label="PDF 축소" className={`${secondaryButton} min-w-11 text-lg disabled:opacity-50`}
          disabled={zoom <= minZoom} onClick={() => setZoom((value) => Math.max(minZoom, value - zoomStep))}>−</button>
        <output aria-label="확대율" className="min-w-12 text-center text-sm font-semibold tabular-nums">{zoom}%</output>
        <button type="button" aria-label="PDF 확대" className={`${secondaryButton} min-w-11 text-lg disabled:opacity-50`}
          disabled={zoom >= maxZoom} onClick={() => setZoom((value) => Math.min(maxZoom, value + zoomStep))}>+</button>
      </div>}
      <div role="region" aria-label={`${title} PDF 미리보기`} tabIndex={0}
        className={`min-h-0 min-w-0 flex-1 overflow-y-auto overscroll-contain rounded-lg border border-[#e0e8ef] bg-[#f4f7fb] [container-type:size] ${zoom > 100
          ? 'overflow-x-auto' : 'snap-y snap-proximity overflow-x-hidden'}`}>
        {Array.from({ length: pdf.numPages }, (_, index) => (
          <PdfPage key={index + 1} pdf={pdf} pageNumber={index + 1} zoom={zoom} />
        ))}
      </div>
    </>
  )
}
