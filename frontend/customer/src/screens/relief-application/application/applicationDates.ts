export const compensationStartDate = '2024-01-01'
export const awarenessDateLabel = '최초 피해 인지일'
export const awarenessDateHelp = '이번 피해가 발생했다는 사실을 처음 알게 된 날을 선택해 주세요.'
export const awarenessDateBeforeOccurrence = '최초 피해 인지일은 피해 발생일과 같거나 이후여야 합니다.'
export const awarenessTimeLabel = '최초 피해 인지 시각'
export const awarenessTimeRequired = '인지 시각 확인 필요'

const koreaDateFormat = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
})

export function koreaToday(now = new Date()) {
  const parts = koreaDateFormat.formatToParts(now)
  return ['year', 'month', 'day'].map((type) => parts.find((part) => part.type === type)?.value).join('-')
}

export function validApplicationDate(value: string, min?: string, today = koreaToday()) {
  const date = value.slice(0, 10)
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || date.startsWith('0000') || date > today || (min && date < min)) {
    return false
  }
  const parsed = new Date(date + 'T00:00:00Z')
  if (!Number.isFinite(parsed.getTime()) || parsed.toISOString().slice(0, 10) !== date) return false
  return value === date || /^T(?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.\d{1,3})?)?$/.test(value.slice(10))
}

export function earliestAwarenessDate(
  occurrence: string,
  transactions: readonly { date: string }[],
  today = koreaToday(),
): string | undefined {
  const firstTransfer = transactions.map(({ date }) => date).sort()[0]
  if (!validApplicationDate(occurrence, undefined, today)) return firstTransfer
  if (transactions.length > 1 && firstTransfer && firstTransfer > occurrence) return firstTransfer
  return occurrence
}

export function awarenessDateIssue(noticed: string, min?: string) {
  return noticed && min && noticed < min ? awarenessDateBeforeOccurrence : ''
}

export function validAwarenessTime(value: string) {
  return /^(?:[01]\d|2[0-3]):[0-5]\d$/.test(value)
}

export function compensationDateIssue(occurrence: string, noticed: string, today = koreaToday()) {
  if (validApplicationDate(occurrence, undefined, today) && occurrence < compensationStartDate) {
    return '자율배상은 2024년 1월 1일부터 발생한 사고만 신청할 수 있어요.'
  }
  if (!validApplicationDate(noticed, undefined, today)) return ''

  const [year, month, day] = noticed.slice(0, 10).split('-').map(Number)
  const deadlineYear = year + 3
  const lastDay = new Date(Date.UTC(deadlineYear, month, 0)).getUTCDate()
  const deadline = [String(deadlineYear).padStart(4, '0'), String(month).padStart(2, '0'), String(Math.min(day, lastDay)).padStart(2, '0')].join('-')
  return today > deadline ? '사고를 알게 된 날부터 3년이 지나 자율배상 신청 기한이 지났어요.' : ''
}
