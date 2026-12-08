import fontkit from '@pdf-lib/fontkit'
import fontUrl from '@expo-google-fonts/noto-sans-kr/400Regular/NotoSansKR_400Regular.ttf?url'
import { PDFDocument, rgb, type PDFFont } from 'pdf-lib'
import type { Procedure } from '@/application'
import { documentNames, type SnapshotSection, type TestPackage } from './submissionDocuments'
import { awarenessDateLabel, awarenessTimeLabel } from './applicationDates'

type Extra = { label: string; value: string }
type Box = [left: number, top: number, width: number, height: number]
const continuation = '별지 참조'
const dayFormat = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
})

function getForm(packet: TestPackage, key: keyof typeof documentNames) {
  const form = packet.forms.find(({ title }) => title === documentNames[key])
  if (!form) throw new Error('저장된 신청 기록에서 PDF에 필요한 내용을 찾을 수 없어요.')
  return form.sections
}

function getSection(sections: SnapshotSection[], title: string) {
  return sections.find((section) => section.title === title)?.items ?? []
}

function getValue(items: SnapshotSection['items'], label: string) {
  return items.find((item) => item.label === label)?.value ?? ''
}

function clean(value: string) {
  return value.normalize('NFC').replace(/\r\n?/g, '\n').replace(/\t/g, ' ').trim()
}

function amount(value: string) {
  return /^\d+$/.test(value) ? Number(value).toLocaleString('ko-KR') : value
}

function lines(value: string, font: PDFFont, size: number, width: number) {
  return value.split('\n').flatMap((paragraph) => {
    const wrapped: string[] = []
    let line = ''
    for (const character of paragraph) {
      if (line && font.widthOfTextAtSize(line + character, size) > width) {
        wrapped.push(line.trimEnd())
        line = ''
      }
      if (line || character !== ' ') line += character
    }
    wrapped.push(line.trimEnd())
    return wrapped
  })
}

function addContinuation(document: PDFDocument, font: PDFFont, entries: Extra[]) {
  if (!entries.length) return
  const title = '신청서 별지'
  const { width, height } = document.getPage(0).getSize()
  const margin = 48
  const size = 10
  const leading = 15
  const body = entries.flatMap(({ label, value }) => [
    ...lines(label, font, size, width - margin * 2),
    ...lines(value, font, size, width - margin * 2),
    '',
  ])
  const capacity = Math.floor((height - margin * 2 - 35) / leading)
  for (let offset = 0; offset < body.length; offset += capacity) {
    const page = document.addPage([width, height])
    page.drawText(title, { x: margin, y: height - margin, font, size: 16 })
    body.slice(offset, offset + capacity).forEach((line, index) => {
      if (line) page.drawText(line, { x: margin, y: height - margin - 35 - index * leading, font, size })
    })
  }
}

function formWriter(document: PDFDocument, font: PDFFont, referenceWidth: number, referenceHeight: number) {
  const [page] = document.getPages()
  const extras: Extra[] = []
  // Positions measured from the supplied one-page form, with the origin at its upper-left corner.
  const sx = page.getWidth() / referenceWidth
  const sy = page.getHeight() / referenceHeight
  function place(box: Box, raw: string, label: string, multi = false) {
    const value = clean(raw)
    if (!value) return
    const [left, top, width, height] = box
    const maxWidth = width * sx
    const maxHeight = height * sy
    let size = 9
    let fitted: string[] = []
    for (; size >= 7.5; size -= 0.5) {
      fitted = multi ? lines(value, font, size, maxWidth) : [value.replace(/\n/g, ' ')]
      if (fitted.length * size * 1.3 <= maxHeight &&
        fitted.every((line) => font.widthOfTextAtSize(line, size) <= maxWidth)) break
    }
    if (size < 7.5) {
      extras.push({ label, value })
      size = 8
      fitted = [continuation]
    }
    fitted.forEach((line, index) => {
      if (line) page.drawText(line, { x: left * sx, y: page.getHeight() - top * sy - size - index * size * 1.3, font, size })
    })
  }
  return { page, extras, sx, sy, place }
}

function fillRelief(document: PDFDocument, font: PDFFont, packet: TestPackage, date: string[]) {
  const sections = getForm(packet, 'refund')
  const victim = getSection(sections, '피해자')
  const debit = getSection(sections, '신청내용 · 피해자 계좌의 송금·이체·이전내역')
  const refund = getSection(sections, '피해환급자산 입금·이전 계좌등')
  const recipients = sections.filter(({ title }) => title.startsWith('사기이용계좌등 입금·이전내역'))
  const { page, extras, sx, sy, place } = formWriter(document, font, 1438, 2032)
  const series = (values: string[]) =>
    values.length < 2 ? (values[0] ?? '') : values.map((value, index) => value && `${index + 1}. ${value}`).filter(Boolean).join(' / ')
  const receiver = (label: string, repeat = false) => {
    const values = recipients.map(({ items }) => getValue(items, label))
    return !repeat && new Set(values).size === 1 ? values[0] : series(values)
  }
  const asset = getValue(debit, '자산종류')
  const amounts = asset === '가상자산' ? '가상자산의 종류 및 수량' : '금액 (원)'
  const displayAmount = (value: string) => value && asset !== '가상자산' ? `${amount(value)}원` : value
  const reason = getSection(sections, '피해구제 신청사유')
    .filter(({ value }) => value)
    .map(({ label, value }) => label === '피해구제 신청사유' ? value : `${label}  ${value}`)
    .join('\n')

  place([317, 374, 530, 31], getValue(victim, '성명'), '피해자 성명')
  place([866, 374, 380, 31], getValue(victim, '생년월일'), '생년월일')
  place([317, 451, 928, 31], getValue(victim, '주소'), '주소')
  place([317, 528, 259, 31], getValue(victim, '전화번호'), '전화번호')
  place([594, 528, 253, 31], getValue(victim, '휴대전화번호'), '휴대전화번호')
  place([866, 528, 380, 31], getValue(victim, '전자우편주소'), '전자우편주소')

  place([467, 626, 303, 26], getValue(debit, '금융회사등'), '출금 금융회사')
  place([792, 626, 234, 26], getValue(debit, '개설점포'), '개설점포')
  place([1050, 626, 196, 26], asset, '자산종류')
  place([467, 690, 560, 26], getValue(debit, '계좌번호 또는 계정정보'), '출금 계좌')
  place([1050, 690, 196, 26], getValue(debit, '명의인'), '출금 계좌 명의인')
  place([467, 744, 300, 29], series(debit.filter(({ label }) => label.startsWith('송금·이체·이전일시')).map(({ value }) => value)), '송금·이체·이전일시', true)
  place([792, 744, 446, 29], series(debit.filter(({ label }) => label.startsWith(amounts)).map(({ value }) => displayAmount(value))), '송금·이체·이전 금액 또는 수량', true)

  place([467, 815, 303, 26], receiver('금융회사등'), '사기이용계좌 금융회사', true)
  place([792, 815, 234, 26], receiver('계좌번호 또는 계정정보'), '사기이용계좌 번호', true)
  place([1050, 815, 194, 26], receiver('명의인'), '사기이용계좌 명의인', true)
  place([467, 880, 303, 26], receiver('입금·이전일시', true), '입금·이전일시', true)
  place([792, 880, 446, 26], series(recipients.map(({ items }) => displayAmount(getValue(items, amounts)))), '입금·이전 금액 또는 수량', true)

  place([467, 951, 301, 32], getValue(refund, '금융회사등'), '환급 금융회사')
  place([792, 951, 234, 32], getValue(refund, '계좌번호 또는 계정정보'), '환급 계좌')
  place([1050, 951, 196, 32], getValue(refund, '명의인'), '환급 계좌 명의인')
  place([195, 1145, 1050, 153], reason, '피해구제 신청사유', true)
  place([997, 1425, 58, 30], date[0], '신청 연도')
  place([1098, 1425, 35, 30], date[1], '신청 월')
  place([1175, 1425, 35, 30], date[2], '신청 일')
  place([725, 1482, 330, 33], packet.signature.name, '신청인')
  const addressee = getValue(getSection(sections, '신청 확인'), '제출할 금융회사등')
  if (addressee) {
    page.drawRectangle({ x: 198 * sx, y: page.getHeight() - 1591 * sy, width: 327 * sx, height: 47 * sy, color: rgb(1, 1, 1) })
    place([208, 1551, 305, 36], addressee, '제출할 금융회사등')
  }
  addContinuation(document, font, extras)
}

function fillCompensation(document: PDFDocument, font: PDFFont, packet: TestPackage, date: string[]) {
  const application = getForm(packet, 'compensation')
  const applicant = getSection(application, '신청인')
  const damage = getSection(application, '피해 거래')
  const report = getSection(application, '신고 및 피해구제 접수')
  const { page, extras, sx, sy, place } = formWriter(document, font, 992, 1403)

  place([247, 260, 235, 32], getValue(applicant, '성명'), '신청인 성명')
  place([671, 260, 234, 32], getValue(applicant, '생년월일'), '생년월일')
  place([247, 311, 235, 32], getValue(applicant, '휴대전화번호'), '휴대전화')
  place([671, 311, 234, 32], getValue(applicant, '전자우편주소'), '이메일')

  const noticedDate = getValue(damage, awarenessDateLabel)
  const noticed = noticedDate
    ? [noticedDate, getValue(damage, awarenessTimeLabel)].filter(Boolean).join(' ')
    : getValue(damage, '최초 피해를 알게 된 일시')
  place([247, 414, 235, 32], getValue(damage, '출금 계좌번호 또는 계정정보'), '우리은행 출금계좌')
  place([671, 414, 234, 32], amount(getValue(damage, '이체 피해액 합계')), '이체 피해액 합계')
  place([247, 464, 235, 32], noticed, '이체를 알게 된 일시')
  place([671, 464, 234, 32], getValue(damage, '지급정지 요청 일시'), '지급정지 요청 일시')

  const columns = [
    [128, 168, '송금·이체·이전일시'],
    [316, 125, '받는 금융회사등'],
    [463, 180, '받는 계좌번호 또는 계정정보'],
    [663, 101, '받는 계좌 명의인'],
    [781, 131, '송금·이체·이전 금액 (원)'],
  ] as const
  const transactions = application.filter(({ title }) => /^피해 거래 \d+$/.test(title))
  transactions.forEach(({ items }, index) => {
    for (const [left, width, label] of columns) {
      const raw = getValue(items, label)
      const value = label.endsWith('(원)') ? amount(raw) : raw
      const fieldLabel = '피해 거래 ' + (index + 1) + ' · ' + label
      if (index < 3) place([left, 580 + index * 45, width, 30], value, fieldLabel)
      else if (value) extras.push({ label: fieldLabel, value })
    }
  })

  const reportRef = [getValue(report, '수사기관 신고일'), getValue(report, '경찰 사건번호')].filter(Boolean).join(' · ')
  const reliefRef = [getValue(report, '기존 피해구제 신청일'), getValue(report, '기존 신청에서 안내받은 접수번호')].filter(Boolean).join(' · ')
  place([247, 796, 235, 30], getValue(report, '수사기관'), '수사기관')
  place([671, 796, 234, 30], reportRef, '신고일·사건번호')
  place([247, 890, 235, 30], getValue(report, '피해구제 신청 은행'), '피해구제 신청 은행')
  place([671, 890, 234, 30], reliefRef, '신청일·접수번호')

  const statuses: Record<string, number> = { 미신청: 252, '진행 중': 403, 종결: 553, '확인 중': 702 }
  const checkbox = statuses[getValue(report, '피해구제 상태')]
  if (checkbox !== undefined) {
    const point = (x: number, y: number) => ({ x: (checkbox + x) * sx, y: page.getHeight() - y * sy })
    const color = rgb(0.08, 0.15, 0.23)
    page.drawLine({ start: point(4, 854), end: point(7, 858), thickness: 1, color })
    page.drawLine({ start: point(7, 858), end: point(14, 849), thickness: 1, color })
  }

  const occurrence = getValue(damage, '사고 발생일')
  const narrative = [
    occurrence && '사고 발생일 ' + occurrence,
    ...getSection(application, '사고 경위').map(({ value }) => value),
  ].filter(Boolean).join('\n')
  place([247, 1009, 658, 106], narrative, '사고 경위', true)
  place([163, 1231, 152, 29], date.join('-'), '작성일')
  place([449, 1231, 159, 29], packet.signature.name, '신청인')
  addContinuation(document, font, extras)
}

export async function createApplicationPdf(procedure: Procedure, packet: TestPackage) {
  const template = procedure === 'refund' ? 'relief-application.pdf' : 'withwon-compensation-application.pdf'
  const [templateResponse, fontResponse] = await Promise.all([
    fetch(`${import.meta.env.BASE_URL}forms/${template}`),
    fetch(fontUrl),
  ])
  if (!templateResponse.ok || !fontResponse.ok) throw new Error('PDF 양식을 불러오지 못했어요. 다시 시도해 주세요.')
  const [templateBytes, fontBytes] = await Promise.all([templateResponse.arrayBuffer(), fontResponse.arrayBuffer()])
  const document = await PDFDocument.load(templateBytes, { updateMetadata: false })
  document.registerFontkit(fontkit)
  // NotoSansKR의 calt는 한글 뒤 공백을, locl은 숫자를 유니코드가 없는 다른 글리프로 바꾼다.
  // pdf-lib가 잰 폭과 pdf.js가 그린 폭이 달라져 긴 글이 칸 밖으로 나가므로 둘 다 끈다.
  const font = await document.embedFont(fontBytes, { features: { calt: false, locl: false } })
  const parts = dayFormat.formatToParts(new Date(packet.signature.signedAt))
  const date = ['year', 'month', 'day'].map((type) => parts.find((part) => part.type === type)?.value ?? '')
  if (procedure === 'refund') fillRelief(document, font, packet, date)
  else fillCompensation(document, font, packet, date)
  const bytes = await document.save({ updateFieldAppearances: false })
  return new Blob([new Uint8Array(bytes)], { type: 'application/pdf' })
}
