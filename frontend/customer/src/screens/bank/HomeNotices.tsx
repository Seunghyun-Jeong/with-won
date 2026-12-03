import { useRef, useState, type PointerEvent } from 'react'
import { Icon } from '@/components/ui'
import styles from './HomeNotices.module.scss'

const homeNotices = [
  {
    title: '보이스피싱 피해 구제 신청',
    description: '신청 절차와 준비 서류를 확인하세요.',
    requiresLogin: true,
    opensApplication: true,
  },
  {
    title: '우리두근두근행운적금',
    description: '저축에 행운을 더하는 적금 이벤트',
  },
  {
    title: '우리 WON 생활 혜택',
    description: '일상에서 만나는 새로운 혜택',
    requiresLogin: true,
  },
  {
    title: '올겨울 청약 Green Green',
    description: '청약저축 이벤트를 만나보세요.',
  },
]

export function HomeNotices({ signedIn, onApply, onClose }: { signedIn: boolean; onApply: () => void; onClose: () => void }) {
  const notices = signedIn ? homeNotices : homeNotices.filter(({ requiresLogin }) => !requiresLogin)
  const [index, setIndex] = useState(0)
  const viewport = useRef<HTMLDivElement>(null)
  const drag = useRef<{ x: number; left: number } | null>(null)

  const goTo = (position: number) => {
    const track = viewport.current
    if (!track) return
    const page = Math.max(0, Math.min(position, notices.length - 1))
    track.scrollTo({ left: page * track.clientWidth })
  }

  const finishDrag = (event: PointerEvent<HTMLDivElement>) => {
    const start = drag.current
    const track = event.currentTarget
    drag.current = null
    if (!start || !track.hasPointerCapture(event.pointerId)) return

    const startPage = Math.round(start.left / track.clientWidth)
    const nearestPage = Math.round(track.scrollLeft / track.clientWidth)
    const distance = start.x - event.clientX
    const step = event.type === 'pointerup' && Math.abs(distance) > 36 ? Math.sign(distance) : 0
    delete track.dataset.dragging
    track.releasePointerCapture(event.pointerId)
    goTo(nearestPage === startPage ? startPage + step : nearestPage)
  }

  return (
    <section aria-label="홈 알림">
      <div className={styles.card}>
        <div
          ref={viewport}
          className={styles.viewport}
          onScroll={(event) => {
            const track = event.currentTarget
            setIndex(Math.round(track.scrollLeft / track.clientWidth))
          }}
          onPointerDown={(event) => {
            if (event.pointerType !== 'mouse' || event.button !== 0) return
            drag.current = { x: event.clientX, left: event.currentTarget.scrollLeft }
          }}
          onPointerMove={(event) => {
            const start = drag.current
            if (!start || event.pointerType !== 'mouse') return
            const track = event.currentTarget
            const distance = start.x - event.clientX
            if (!track.hasPointerCapture(event.pointerId)) {
              if (Math.abs(distance) < 6) return
              track.setPointerCapture(event.pointerId)
              track.dataset.dragging = 'true'
            }
            track.scrollLeft = start.left + distance
          }}
          onPointerLeave={(event) => {
            if (!event.currentTarget.hasPointerCapture(event.pointerId)) drag.current = null
          }}
          onPointerUp={finishDrag}
          onPointerCancel={finishDrag}
        >
          {notices.map(({ title, description, opensApplication }, position) => {
            const message = (
              <>
                <span className={styles.icon} aria-hidden="true">
                  {opensApplication ? '🚨' : '🎁'}
                </span>
                <span className={styles.message}>
                  <span className={styles.title}>{title}</span>
                  <span className={styles.description}>{description}</span>
                </span>
              </>
            )

            return (
              <div key={title} className={styles.slide} aria-hidden={position !== index}>
                {opensApplication ? (
                  <button
                    type="button"
                    className={styles.content}
                    tabIndex={index === 0 ? 0 : -1}
                    onClick={onApply}
                  >
                    {message}
                  </button>
                ) : (
                  <div className={styles.content}>{message}</div>
                )}
              </div>
            )
          })}
        </div>
        <button type="button" aria-label="홈 알림 닫기" className={styles.close} onClick={onClose}>
          <Icon name="close" size={18} />
        </button>
      </div>
      <div className={styles.pagination} role="group" aria-label="알림 페이지">
        {notices.map(({ title }, position) => (
          <button
            key={title}
            type="button"
            aria-label={`알림 ${position + 1} / ${notices.length}: ${title}`}
            aria-pressed={index === position}
            className={styles.dot}
            onClick={() => goTo(position)}
          >
            <span />
          </button>
        ))}
      </div>
    </section>
  )
}
