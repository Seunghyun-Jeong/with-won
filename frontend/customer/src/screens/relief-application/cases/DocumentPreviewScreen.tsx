import type { Dispatch, SetStateAction } from 'react'
import { ScreenLayout } from '@/components/ScreenLayout'
import { secondary, Notice, Heading } from '@/components/ui'

type DocumentPreviewScreenProps = {
  preview: string
  applicantName: string
  zoom: number
  setZoom: Dispatch<SetStateAction<number>>
}

export function DocumentPreviewScreen({ preview, applicantName, zoom, setZoom }: DocumentPreviewScreenProps) {
  return (
    <ScreenLayout title="증빙 원본 보기">
      <Heading title="증빙 원본" description={preview} />
      <Notice>
        증빙 서류 미리보기 예시예요.
      </Notice>
      <div className="mt-5 overflow-auto rounded-xl border border-[#cdddf5] bg-[#e2eaf5] p-5">
        <div className="min-h-72 origin-top bg-white p-6 shadow-sm" style={{ width: `${zoom}%` }}>
          <h3 className="mb-8 border-b border-[#d2ddeb] pb-4 text-center text-xl font-bold">
            {preview.replace(/\.[^.]+$/, '')}
          </h3>
          {[
            ['접수 유형', '보이스피싱 피해구제'],
            ['신청인', applicantName],
            ['신청 절차', '환급 · 자율배상'],
            ['첨부 증빙', '사건사고사실확인원 외'],
            ['제출일', '2026.11.25'],
          ].map(([label, value]) => (
            <div
              key={label}
              className="flex flex-wrap justify-between gap-3 border-b border-[#e5ebf5] py-3 text-sm"
            >
              <b>{label}</b>
              <span>{value}</span>
            </div>
          ))}
        </div>
      </div>
      <div className="mt-4 flex items-center justify-center gap-4">
        <button className={secondary} onClick={() => setZoom((z) => Math.max(75, z - 25))}>
          축소
        </button>
        <span className="text-sm">{zoom}%</span>
        <button className={secondary} onClick={() => setZoom((z) => Math.min(200, z + 25))}>
          확대
        </button>
      </div>
    </ScreenLayout>
  )
}
