import { useCallback, useEffect, useRef, useState } from 'react'
import { customerApiCode, customerApiMessage, type CustomerApi, type Precheck, type PrecheckEvidence } from '@/customerApi'
import { mutedText, inputStyle, secondaryButton } from './DocumentAttachments'

const confirmDocuments = ['ID_CARD', 'RELIEF_APPLICATION', 'INCIDENT_CONFIRMATION']
const documentLabels: Record<string, string> = {
  ID_CARD: '신분증 사본', RELIEF_APPLICATION: '피해구제신청서', INCIDENT_CONFIRMATION: '사건사고사실확인원',
}
const primaryButton = 'min-h-11 rounded-xl bg-[#1975ce] px-4 py-2 text-sm font-bold text-white hover:bg-[#1264ad] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#126ac0] disabled:opacity-55'

// 4초마다(점검 중인 서류가 있으면 1초마다) 사전 점검을 다시 읽는다. refreshKey가 바뀌면(서류를 올리거나 지우면) 바로 다시 읽는다.
export function usePrecheck(api: CustomerApi | undefined, incidentId: number | undefined, refreshKey: string | number) {
  const [precheck, setPrecheck] = useState<Precheck>()
  const epoch = useRef(0)
  const checking = precheck?.evidences.some((item) => item.status === 'CHECKING') ?? false
  useEffect(() => {
    if (!api || incidentId === undefined) return
    const controller = new AbortController()
    function refresh() {
      if (!api || incidentId === undefined || document.visibilityState === 'hidden') return
      const started = epoch.current
      api.prechecks(incidentId, controller.signal).then((report) => {
        // 요청 중에 확인 응답이 먼저 반영됐다면 늦게 온 옛 조회 결과로 되돌리지 않는다.
        if (!controller.signal.aborted && started === epoch.current) setPrecheck(report)
      }).catch(() => {})
    }
    refresh()
    const timer = window.setInterval(refresh, checking ? 1000 : 4000)
    return () => { controller.abort(); window.clearInterval(timer) }
  }, [api, incidentId, refreshKey, checking])
  const replace = useCallback((next: Precheck) => { epoch.current += 1; setPrecheck(next) }, [])
  return [precheck, replace] as const
}

export const documentsPendingNotice = '첨부한 서류마다 읽은 내용을 확인해야 다음으로 넘어갈 수 있어요.'

// 서버가 서류별로 막힘 여부와 확인 여부를 합쳐 주므로 앱은 이 값만 본다.
export const documentsConfirmed = (precheck?: Precheck) => precheck?.canProceed === true

const blockedTitles: Record<string, string> = {
  WRONG_DOCUMENT: '잘못된 서류예요', UNREADABLE: '서류를 읽을 수 없어요', NOT_CONSENTED: '외부 AI 동의가 필요해요',
}

export type BlockedDocument = { evidenceFileId: number; documentType: string; title: string }

// 다시 올려야 하는 서류와 그 안내. 서류를 올린 칸에 붙여 보여 주려고 두 화면이 같이 쓴다.
export function blockedDocuments(precheck?: Precheck): BlockedDocument[] {
  return (precheck?.evidences ?? []).flatMap((item) => {
    if (item.status !== 'BLOCKED' && item.status !== 'NOT_CONSENTED') return []
    const reason = item.reasons[0]
    const code = reason?.code ?? (item.status === 'NOT_CONSENTED' ? 'NOT_CONSENTED' : 'WRONG_DOCUMENT')
    return [{ evidenceFileId: item.evidenceFileId, documentType: item.documentType,
      title: blockedTitles[code] ?? '잘못된 서류예요' }]
  })
}

export function BlockedNotice({ blocked, className = '' }: { blocked: BlockedDocument; className?: string }) {
  return <p role="alert" className={`flex items-center gap-2 rounded-xl border border-[#f2d0c4] bg-[#fff4ef] p-3 text-sm font-bold text-[#8d321d] ${className}`}>
    <span aria-hidden="true" className="grid size-5 shrink-0 place-items-center rounded-full bg-[#8d321d] text-xs text-white">!</span>
    {blocked.title}
  </p>
}

const isAmount = (key: string) => key === 'damageAmount' || key.endsWith('Amount')
const placeholder = (key: string) => key.endsWith('At') ? 'yyyy-MM-dd HH:mm'
  : key === 'birthDate' || key === 'issueDate' ? 'yyyy-MM-dd' : undefined
const shown = (key: string, value: string) => isAmount(key) && value ? Number(value).toLocaleString('ko-KR') : value

type Values = Record<string, string>

// skipBlocked: 막힌 서류의 경고를 서류 칸에 따로 붙이는 화면에서는 여기서 또 보여 주지 않는다.
export function DocumentConfirmations({ api, incidentId, precheck, onChange, disabled, skipBlocked }: {
  api: CustomerApi
  incidentId: number
  precheck: Precheck
  onChange: (next: Precheck) => void
  disabled?: boolean
  skipBlocked?: boolean
}) {
  const blocked = blockedDocuments(precheck)
  const items = precheck.evidences.filter(({ evidenceFileId }) => !blocked.some((item) => item.evidenceFileId === evidenceFileId)).sort((a, b) =>
    confirmDocuments.indexOf(a.documentType) - confirmDocuments.indexOf(b.documentType))
  return <section aria-label="서류 내용 확인" className="space-y-3">
    {!skipBlocked && blocked.map((item) => <div key={item.evidenceFileId} className="space-y-2">
      <h3 className="font-bold text-[#203b57]">{documentLabels[item.documentType] ?? item.documentType}</h3>
      <BlockedNotice blocked={item} />
    </div>)}
    {/* 앱이 서버보다 먼저 배포되면 응답에 fields가 없다. 그때는 카드 대신 점검 문구만 보여 줘 화면이 죽지 않게 한다. */}
    {items.map((item) => {
      if (confirmDocuments.includes(item.documentType) && item.fields) {
        return <ConfirmationCard key={item.evidenceFileId} api={api} incidentId={incidentId} item={item} onChange={onChange} disabled={disabled} />
      }
      const messages = [...item.reasons, ...item.notices].map(({ message }) => message)
      return messages.length ? <div key={item.evidenceFileId} className="space-y-1 rounded-xl bg-[#f4f7fa] p-3 text-sm">
        {messages.map((message) => <p key={message}>{message}</p>)}
      </div> : null
    })}
  </section>
}

function ConfirmationCard({ api, incidentId, item, onChange, disabled }: {
  api: CustomerApi
  incidentId: number
  item: PrecheckEvidence
  onChange: (next: Precheck) => void
  disabled?: boolean
}) {
  // 조회가 4초마다 새 값을 가져와도 사용자가 입력한 칸은 그대로 두려고, 고친 칸만 따로 들고 있다.
  // 서류가 다시 올라가면 evidenceVersionId가 바뀌어 카드가 새로 시작한다.
  const [typed, setTyped] = useState<{ version: number; values: Values }>({ version: item.evidenceVersionId, values: {} })
  const [manual, setManual] = useState(false)
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const own = typed.version === item.evidenceVersionId ? typed.values : {}
  const label = documentLabels[item.documentType] ?? item.documentType
  const confirmed = item.confirmation !== null && !editing
  const reading = item.status === 'CHECKING' && !manual && !item.confirmation
  const base: Values = item.confirmation
    ? Object.fromEntries(item.confirmation.fields.map(({ key, value }) => [key, value]))
    : Object.fromEntries(item.fields.map(({ key, value }) => [key, value ?? '']))
  const value = (key: string) => own[key] ?? base[key] ?? ''
  const missing = item.fields.some(({ key, required }) => required && !value(key).trim())

  async function confirm() {
    if (busy || missing) return
    setBusy(true)
    setError('')
    try {
      const values = Object.fromEntries(item.fields.map(({ key }) => [key, value(key)]))
      onChange(await api.confirmEvidence(incidentId, item.evidenceFileId, item.evidenceVersionId, values))
      setTyped({ version: item.evidenceVersionId, values: {} })
      setEditing(false)
    } catch (issue) {
      const code = customerApiCode(issue)
      setError(code === 'EVIDENCE_VERSION_STALE' ? '서류가 다시 올라와서 새로 읽은 내용을 불러왔어요. 한 번 더 확인해 주세요.'
        : code === 'CONFIRMATION_NOT_ALLOWED' ? '이 서류는 확인할 수 없어요. 서류를 다시 올려 주세요.' : customerApiMessage(issue))
      if (code === 'EVIDENCE_VERSION_STALE' || code === 'CONFIRMATION_NOT_ALLOWED') {
        await api.prechecks(incidentId).then(onChange).catch(() => {})
      }
    } finally {
      setBusy(false)
    }
  }

  return <div className="space-y-3 rounded-2xl border border-[#e0e8ef] bg-white p-4">
    <div className="flex items-center justify-between gap-2">
      <h3 className="font-bold text-[#203b57]">{label}</h3>
      {confirmed && <span className="shrink-0 rounded-md bg-[#e0f5ee] px-2 py-1 text-xs font-bold text-[#146450]">확인함</span>}
    </div>
    {reading ? <div role="status" className="space-y-2">
      <p className={mutedText}>서류를 읽고 있어요.</p>
      <button type="button" className={secondaryButton} onClick={() => setManual(true)}>직접 입력하기</button>
    </div> : <>
      {!confirmed && <p className="text-sm font-semibold text-[#203b57]">
        {item.status === 'UNAVAILABLE' ? '서류를 자동으로 읽지 못했어요. 내용을 직접 입력해 주세요.' : '이 내용이 맞나요?'}
      </p>}
      {item.notices.map(({ message }) => <p key={message} className={mutedText}>{message}</p>)}
      {confirmed ? <dl className="space-y-1 text-sm">
        {item.confirmation?.fields.map((field) => <div key={field.key} className="flex justify-between gap-3">
          <dt className="shrink-0 text-[#545d65]">{field.label}</dt>
          <dd className="font-semibold [overflow-wrap:anywhere]">{shown(field.key, field.value) || '-'}</dd>
        </div>)}
      </dl> : <div className="space-y-2">
        {item.fields.map((field) => {
          const id = `confirm-${item.evidenceFileId}-${field.key}`
          return <label key={field.key} htmlFor={id} className="block space-y-1 text-sm font-semibold">
            <span>{field.label}{field.required && <span className="ml-1 text-[#a23a19]" aria-label="필수">*</span>}</span>
            <input id={id} className={inputStyle} disabled={busy || disabled} required={field.required}
              inputMode={isAmount(field.key) ? 'numeric' : undefined} placeholder={placeholder(field.key)}
              value={shown(field.key, value(field.key))}
              onChange={(event) => {
                const next = isAmount(field.key) ? event.target.value.replace(/\D/g, '') : event.target.value
                setTyped({ version: item.evidenceVersionId, values: { ...own, [field.key]: next } })
              }} />
          </label>
        })}
      </div>}
      {error && <p role="alert" className="text-sm text-[#a23a19]">{error}</p>}
      {confirmed
        ? <button type="button" className={secondaryButton} disabled={disabled} onClick={() => setEditing(true)}>고치기</button>
        : <button type="button" className={primaryButton} disabled={busy || disabled || missing} onClick={() => void confirm()}>
          {busy ? '확인 중' : '확인'}
        </button>}
    </>}
  </div>
}
