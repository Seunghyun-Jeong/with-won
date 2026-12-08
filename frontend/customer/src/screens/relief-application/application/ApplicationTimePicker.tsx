import * as Dialog from '@radix-ui/react-dialog'
import { useState } from 'react'
import { applicationButton } from './ApplicationStepLayout'
import { inputStyle } from './DocumentAttachments'

const periods = ['오전', '오후']
const hours = Array.from({ length: 12 }, (_, index) => String(index + 1))
const minutes = Array.from({ length: 60 }, (_, index) => String(index).padStart(2, '0'))

type TimeParts = { period: string; hour: string; minute: string }

export function timeParts(value: string): TimeParts {
  const [hour = '', minute = ''] = value.split(':')
  if (!/^(?:[01]\d|2[0-3])$/.test(hour) || !/^[0-5]\d$/.test(minute)) {
    return { period: '', hour: '', minute: '' }
  }
  const hourNumber = Number(hour)
  return { period: hourNumber < 12 ? '오전' : '오후', hour: String(hourNumber % 12 || 12), minute }
}

export function timeValue({ period, hour, minute }: TimeParts) {
  if (!period || !hour || !minute) return ''
  const hour24 = Number(hour) % 12 + (period === '오후' ? 12 : 0)
  return `${String(hour24).padStart(2, '0')}:${minute}`
}

export function TimeChoices({ selection, onChange }: {
  selection: TimeParts
  onChange: (value: TimeParts) => void
}) {
  const choices = [
    { key: 'period', label: '오전·오후', values: periods },
    { key: 'hour', label: '시', values: hours },
    { key: 'minute', label: '분', values: minutes },
  ] as const

  return (
    <div className="grid grid-cols-3 gap-2">
      {choices.map(({ key, label, values }) => (
        <select
          key={key}
          aria-label={label}
          className={inputStyle}
          value={selection[key]}
          onChange={(event) => onChange({ ...selection, [key]: event.currentTarget.value })}
        >
          <option value="" disabled>--</option>
          {values.map((value) => <option key={value} value={value}>{value}</option>)}
        </select>
      ))}
    </div>
  )
}

export function ApplicationTimePicker({ label, value, onChange }: {
  label: string
  value: string
  onChange: (value: string) => void
}) {
  const [open, setOpen] = useState(false)
  const [selection, setSelection] = useState(() => timeParts(value))
  const pending = timeValue(selection)

  return (
    <Dialog.Root open={open} onOpenChange={(next) => {
      if (next) setSelection(timeParts(value))
      setOpen(next)
    }}>
      <Dialog.Trigger
        type="button"
        aria-label={value ? `${label} ${value}` : label}
        className={`${inputStyle} text-left`}
      >
        {value || '--:--'}
      </Dialog.Trigger>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-40 bg-black/45" />
        <Dialog.Content
          aria-describedby={undefined}
          className="fixed top-1/2 left-1/2 z-50 w-[calc(100%-32px)] max-w-[380px] -translate-x-1/2 -translate-y-1/2 space-y-3 rounded-2xl bg-white p-4 shadow-xl"
        >
          <Dialog.Title className="sr-only">{label}</Dialog.Title>
          <TimeChoices selection={selection} onChange={setSelection} />
          <button
            type="button"
            className={applicationButton}
            disabled={!pending}
            onClick={() => {
              if (pending) {
                onChange(pending)
                setOpen(false)
              }
            }}
          >
            확인
          </button>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  )
}
