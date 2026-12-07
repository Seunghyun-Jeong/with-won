import * as Dialog from '@radix-ui/react-dialog'
import { useEffect, useState } from 'react'
import { secondaryButton } from './DocumentAttachments'
import { documentNames } from './submissionDocuments'

const title = documentNames.compensation + ' 및 문진표'

export function ReviewedPdfActions({ file }: { file: Blob }) {
  const [source, setSource] = useState<{ file: Blob; url: string }>()
  const url = source?.file === file ? source?.url : undefined
  useEffect(() => {
    if (!file) return
    const source = URL.createObjectURL(file)
    setSource({ file, url: source })
    return () => URL.revokeObjectURL(source)
  }, [file])

  return (
    <section aria-label={title} className="space-y-2 rounded-xl border border-[#e0e8ef] p-3">
      <h4 className="text-sm font-bold text-[#203b57]">{title}</h4>
      <div className="flex flex-wrap gap-2">
        <Dialog.Root>
          <Dialog.Trigger asChild>
            <button type="button" className={secondaryButton} disabled={!url}>PDF 읽기</button>
          </Dialog.Trigger>
          {url && (
            <Dialog.Portal>
              <Dialog.Overlay className="fixed inset-0 z-40 bg-black/55" />
              <Dialog.Content aria-describedby={undefined}
                className="fixed left-1/2 top-1/2 z-50 flex max-h-[90dvh] w-[calc(100%-24px)] max-w-3xl -translate-x-1/2 -translate-y-1/2 flex-col gap-3 rounded-2xl bg-white p-4 shadow-xl">
                <div className="flex items-center justify-between gap-2">
                  <Dialog.Title className="font-bold">{title} PDF</Dialog.Title>
                  <Dialog.Close asChild>
                    <button type="button" className={secondaryButton}>닫기</button>
                  </Dialog.Close>
                </div>
                <iframe className="h-[min(70dvh,720px)] min-h-0 w-full rounded-lg border border-[#e0e8ef]"
                  title={`${title} PDF 미리보기`} src={url} />
                <a className="self-start text-sm font-semibold text-[#1264ad] underline" href={url}
                  target="_blank" rel="noreferrer">새 탭에서 열기</a>
              </Dialog.Content>
            </Dialog.Portal>
          )}
        </Dialog.Root>
        {url ? (
          <a className={`${secondaryButton} inline-flex items-center`} href={url}
            download={`${title}.pdf`}>PDF 다운로드</a>
        ) : (
          <button type="button" className={secondaryButton} disabled>PDF 다운로드</button>
        )}
      </div>
    </section>
  )
}
