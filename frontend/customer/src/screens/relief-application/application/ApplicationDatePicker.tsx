import * as Dialog from '@radix-ui/react-dialog'
import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { Icon } from '@/components/ui'
import { applicationButton } from './ApplicationStepLayout'
import { TimeChoices, timeParts, timeValue } from './ApplicationTimePicker'
import { inputStyle, secondaryButton } from './DocumentAttachments'
import { koreaToday, validApplicationDate } from './applicationDates'

const week = ['일', '월', '화', '수', '목', '금', '토']
const arrowDays: Record<string, number> = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 }
const utcDate = (value: string) => new Date(value + 'T00:00:00Z')
const twoDigits = (value: number) => String(value).padStart(2, '0')
const calendarControl =
  'grid size-10 shrink-0 place-items-center rounded-lg text-[#345071] hover:bg-[#edf5fd] focus-visible:outline-2 focus-visible:outline-[#1975ce] disabled:opacity-35'
const calendarSelect =
  'min-h-11 rounded-[10px] border border-[#cdd9e4] bg-white pl-2 text-base text-[#23374c] focus-visible:outline-2 focus-visible:outline-[#1975ce]'

export function ApplicationDatePicker({
  label,
  value,
  onChange,
  type = 'date',
  min,
  required = false,
  confirmTime = false,
  allowDateOnly = false,
  className = inputStyle,
}: {
  label: string
  value: string
  onChange: (value: string) => void
  type?: 'date' | 'datetime-local'
  min?: string
  required?: boolean
  confirmTime?: boolean
  allowDateOnly?: boolean
  className?: string
}) {
  const [open, setOpen] = useState(false)
  const [pendingDate, setPendingDate] = useState('')
  const [pendingTime, setPendingTime] = useState('')
  const [clock, setClock] = useState(() => timeParts(''))
  const [clockOpen, setClockOpen] = useState(false)
  const today = koreaToday()
  const firstMonth = min?.slice(0, 7) ?? '0001-01'
  const lastMonth = today.slice(0, 7)
  const [month, setMonth] = useState(lastMonth)
  const [focusDate, setFocusDate] = useState('')
  const calendar = useRef<HTMLTableElement>(null)
  const jumpToDate = useRef('')
  const [year, monthNumber] = month.split('-')
  const firstDay = utcDate(month + '-01')
  const endOfMonth = new Date(firstDay)
  endOfMonth.setUTCMonth(firstDay.getUTCMonth() + 1, 0)
  const dates = Array.from({ length: endOfMonth.getUTCDate() }, (_, index) => month + '-' + twoDigits(index + 1))
  const available = (date: string) => date <= today && (!min || date >= min)
  const dayToFocus = [focusDate, pendingDate, today, ...dates]
    .find((date) => date.startsWith(month + '-') && available(date))
  const years = Array.from(
    { length: open ? Number(lastMonth.slice(0, 4)) - Number(firstMonth.slice(0, 4)) + 1 : 0 },
    (_, index) => String(Number(lastMonth.slice(0, 4)) - index).padStart(4, '0'),
  )
  const cells = [
    ...Array<undefined>(firstDay.getUTCDay()).fill(undefined),
    ...dates,
  ]
  const hasTime = type === 'datetime-local'
  const time = confirmTime ? timeValue(clock) : pendingTime
  const clockStarted = confirmTime && Object.values(clock).some(Boolean)
  const dateOnly = allowDateOnly && !time && !clockStarted
  const pending = hasTime && pendingDate && !dateOnly ? pendingDate + 'T' + time : pendingDate
  const valid = pendingDate
    ? validApplicationDate(pending, min, today)
    : !required && !time && !clockStarted

  useEffect(() => {
    if (!jumpToDate.current) return
    calendar.current?.querySelector<HTMLButtonElement>(`[data-date="${jumpToDate.current}"]`)?.focus()
    jumpToDate.current = ''
  }, [month, focusDate])

  function changeMonth(next: string) {
    setMonth(next < firstMonth ? firstMonth : next > lastMonth ? lastMonth : next)
  }

  function moveMonth(offset: number) {
    const next = new Date(firstDay)
    next.setUTCMonth(next.getUTCMonth() + offset)
    changeMonth(next.toISOString().slice(0, 7))
  }

  function moveDay(event: KeyboardEvent<HTMLButtonElement>, date: string) {
    const offset = arrowDays[event.key]
    if (offset === undefined) return
    event.preventDefault()
    const next = utcDate(date)
    next.setUTCDate(next.getUTCDate() + offset)
    const target = next.toISOString().slice(0, 10)
    if (!available(target) || target < '0001-01-01') return
    jumpToDate.current = target
    setFocusDate(target)
    changeMonth(target.slice(0, 7))
  }

  return (
    <Dialog.Root open={open} onOpenChange={(next) => {
      if (next) {
        const date = value.slice(0, 10)
        setPendingDate(date)
        setPendingTime(value.slice(11))
        setClock(timeParts(value.slice(11)))
        setClockOpen(false)
        setFocusDate('')
        changeMonth(date ? date.slice(0, 7) : lastMonth)
      }
      setOpen(next)
    }}>
      <Dialog.Trigger
        type="button"
        aria-label={value ? `${label} ${value.replace('T', ' ')}` : `${label} 선택`}
        className={`${className} flex items-center justify-between gap-2 text-left`}
      >
        <span>{value ? value.replace('T', ' ') : '선택'}</span>
        <span aria-hidden="true" className="shrink-0 rotate-90"><Icon name="arrow" size={16} /></span>
      </Dialog.Trigger>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-40 bg-black/45" />
        <Dialog.Content
          aria-describedby={undefined}
          className="fixed top-1/2 left-1/2 z-50 max-h-[calc(100dvh-24px)] w-[calc(100%-32px)] max-w-[380px] -translate-x-1/2 -translate-y-1/2 space-y-3 overflow-y-auto rounded-2xl bg-white p-4 shadow-xl"
        >
          <div className="flex min-h-9 items-center justify-between">
            <Dialog.Title className="text-lg font-bold">{label}</Dialog.Title>
            {!required && pendingDate && (
              <button type="button" aria-label="날짜 선택 해제" className={calendarControl} onClick={() => {
                setPendingDate('')
                setPendingTime('')
                setClock(timeParts(''))
              }}>
                <Icon name="close" size={17} />
              </button>
            )}
          </div>
          <form className="space-y-3" onSubmit={(event) => {
            event.preventDefault()
            if (valid) {
              onChange(pending)
              setOpen(false)
            }
          }}>
            <div className="flex items-center justify-between gap-1.5">
              <button type="button" aria-label="이전 달" className={calendarControl} disabled={month <= firstMonth} onClick={() => moveMonth(-1)}>
                <Icon name="back" size={18} />
              </button>
              <div className="flex min-w-0 items-center gap-1.5">
                <select
                  aria-label="연도"
                  className={`${calendarSelect} w-[100px]`}
                  value={year}
                  onChange={(event) => changeMonth(event.currentTarget.value + '-' + monthNumber)}
                >
                  {years.map((option) => <option key={option} value={option}>{Number(option)}년</option>)}
                </select>
                <select
                  aria-label="월"
                  className={`${calendarSelect} w-[72px]`}
                  value={monthNumber}
                  onChange={(event) => changeMonth(year + '-' + event.currentTarget.value)}
                >
                  {Array.from({ length: 12 }, (_, index) => twoDigits(index + 1)).map((option) => {
                    const key = year + '-' + option
                    return <option key={option} value={option} disabled={key < firstMonth || key > lastMonth}>{Number(option)}월</option>
                  })}
                </select>
              </div>
              <button type="button" aria-label="다음 달" className={calendarControl} disabled={month >= lastMonth} onClick={() => moveMonth(1)}>
                <Icon name="arrow" size={18} />
              </button>
            </div>
            <table ref={calendar} className="w-full table-fixed text-center text-sm" aria-label={`${Number(year)}년 ${Number(monthNumber)}월`}>
              <thead className="text-[#586572]">
                <tr>{week.map((day) => <th key={day} scope="col" className="h-8 font-medium">{day}</th>)}</tr>
              </thead>
              <tbody>
                {Array.from({ length: Math.ceil(cells.length / 7) }, (_, row) => (
                  <tr key={row}>
                    {Array.from({ length: 7 }, (_, column) => {
                      const date = cells[row * 7 + column]
                      return (
                        <td key={column} className="p-0.5">
                          {date && (
                            <button
                              type="button"
                              data-date={date}
                              aria-label={`${Number(year)}년 ${Number(monthNumber)}월 ${Number(date.slice(8))}일`}
                              aria-current={date === today ? 'date' : undefined}
                              aria-pressed={date === pendingDate}
                              disabled={!available(date)}
                              tabIndex={date === dayToFocus ? 0 : -1}
                              onKeyDown={(event) => moveDay(event, date)}
                              onFocus={() => setFocusDate(date)}
                              onClick={() => setPendingDate(date)}
                              className={`h-10 w-full rounded-lg font-semibold focus-visible:outline-2 focus-visible:outline-[#1975ce] disabled:text-[#9da8b3] disabled:line-through ${date === pendingDate && available(date) ? 'bg-[#1975ce] text-white' : 'text-[#23374c] enabled:hover:bg-[#edf5fd]'} ${date === today && date !== pendingDate ? 'ring-1 ring-inset ring-[#c4d9ee]' : ''}`}
                            >
                              {Number(date.slice(8))}
                            </button>
                          )}
                        </td>
                      )
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
            {hasTime && confirmTime && allowDateOnly && (
              <button
                type="button"
                aria-label="시간"
                aria-expanded={clockOpen}
                className={`${inputStyle} flex items-center justify-between gap-2 text-left`}
                onClick={() => setClockOpen((previous) => !previous)}
              >
                <span>{time || '--:--'}</span>
                <Icon name="clock" size={18} />
              </button>
            )}
            {hasTime && (confirmTime ? (!allowDateOnly || clockOpen) && (
              <TimeChoices selection={clock} onChange={setClock} />
            ) : (
              <input
                type="time"
                aria-label="시간"
                step="any"
                className={inputStyle}
                value={pendingTime}
                onChange={(event) => setPendingTime(event.currentTarget.value)}
              />
            ))}
            <div className="grid grid-cols-[auto_minmax(0,1fr)] gap-2">
              <Dialog.Close type="button" className={secondaryButton}>취소</Dialog.Close>
              <button type="submit" className={applicationButton} disabled={!valid}>확인</button>
            </div>
          </form>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  )
}
