import { useEffect } from 'react'
import runnerSprite from '@/assets/not-found-runner.png'
import { WithWonLogo } from '@/components/ScreenLayout'
import { button } from '@/components/ui'
import './NotFoundPage.css'

export function NotFoundPage() {
  useEffect(() => {
    const title = document.title
    document.title = '페이지를 찾을 수 없음 | WithWon'
    return () => { document.title = title }
  }, [])

  return (
    <main className="flex h-full flex-col overflow-y-auto bg-white px-6 py-7 text-center min-[390px]:px-8">
      <div className="my-auto flex flex-col items-center">
        <WithWonLogo />
        <div className="relative my-4 w-full max-w-58" aria-hidden="true">
          <span className="absolute inset-x-[23%] bottom-[7%] h-2.5 rounded-[50%] bg-[#e9f4fc]" />
          <div className="not-found-runner-motion">
            <div className="not-found-runner aspect-square w-full" style={{ backgroundImage: `url("${runnerSprite}")` }} />
          </div>
        </div>
        <h1 className="text-[26px] leading-tight font-extrabold break-keep text-[#152b4d]">
          페이지를 찾을 수 없습니다
        </h1>
        <a className={`${button} mt-7 flex w-full items-center justify-center`} href={import.meta.env.BASE_URL}>
          홈으로 가기
        </a>
      </div>
    </main>
  )
}
