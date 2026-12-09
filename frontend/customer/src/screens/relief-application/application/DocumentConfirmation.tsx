import * as Dialog from '@radix-ui/react-dialog'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { customerApiCode, customerApiMessage, type CustomerApi, type Precheck, type PrecheckEvidence } from '@/customerApi'
import { mutedText, inputStyle, secondaryButton } from './DocumentAttachments'
import { bottomSheet } from '@/components/ui'
import { WibiReading } from '@/components/WibiReading'
import { evidenceDocumentNames } from './submissionDocuments'

const confirmDocuments = ['ID_CARD', 'RELIEF_APPLICATION', 'INCIDENT_CONFIRMATION']
const documentLabel = (type: string) => evidenceDocumentNames[type as keyof typeof evidenceDocumentNames] ?? type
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
  WRONG_DOCUMENT: '잘못된 서류예요', UNREADABLE: '서류를 읽을 수 없어요', NOT_CONSENTED: 'AI 처리 동의가 필요해요',
}

export type BlockedDocument = { evidenceFileId: number; documentType: string; title: string; message?: string }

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

// 확인한 값도 고객 정보나 고른 거래와 다른 서류. 점검 상태는 그대로라 막힌 서류와 달리 확인 창에서 값을 고칠 수 있다.
export function mismatchedDocuments(precheck?: Precheck): BlockedDocument[] {
  return (precheck?.evidences ?? []).flatMap((item) => {
    const reason = item.reasons.find(({ code }) => code === 'CONFIRMED_MISMATCH')
    return reason ? [{ evidenceFileId: item.evidenceFileId, documentType: item.documentType, title: '서류 내용이 달라요', message: reason.message }] : []
  })
}

export function BlockedNotice({ blocked, className = '' }: { blocked: BlockedDocument; className?: string }) {
  return <div role="alert" className={`flex items-start gap-2 rounded-xl border border-[#f2d0c4] bg-[#fff4ef] p-3 text-sm text-[#8d321d] ${className}`}>
    <span aria-hidden="true" className="mt-0.5 grid size-5 shrink-0 place-items-center rounded-full bg-[#8d321d] text-xs text-white">!</span>
    <div className="space-y-1">
      <p className="font-bold">{blocked.title}</p>
      {blocked.message && <p>{blocked.message}</p>}
    </div>
  </div>
}

const isAmount = (key: string) => key === 'damageAmount' || key.endsWith('Amount')
const placeholder = (key: string) => key.endsWith('At') ? 'yyyy-MM-dd HH:mm'
  : key === 'birthDate' || key === 'issueDate' ? 'yyyy-MM-dd' : undefined
const shown = (key: string, value: string) => isAmount(key) && value ? Number(value).toLocaleString('ko-KR') : value

type Values = Record<string, string>

type SheetTarget = { evidenceFileId: number; edit: boolean }
type RetryState = { busyId?: number; errorId?: number; error?: string }

// 앱이 서버보다 먼저 배포되면 응답에 fields가 없다. 그런 서류는 확인 창 없이 점검 문구만 보여 줘 화면이 죽지 않게 한다.
function confirmableItems(precheck?: Precheck) {
  const blocked = blockedDocuments(precheck)
  return (precheck?.evidences ?? []).filter((item) => confirmDocuments.includes(item.documentType) && item.fields
    && !blocked.some(({ evidenceFileId }) => evidenceFileId === item.evidenceFileId))
    .sort((a, b) => confirmDocuments.indexOf(a.documentType) - confirmDocuments.indexOf(b.documentType))
}

// 서류별 확인 창을 연다. 서류가 올라오면 같은 서류 버전당 한 번만 저절로 열어 읽는 동안 로딩을 보여 주고, 닫은 뒤에는 다시 띄우지 않는다.
// 서류 칸마다 붙일 버튼은 controls로, 창 자체는 sheet로 받아 화면에 한 번 그린다.
export function useDocumentConfirmations({ api, incidentId, precheck, onChange, disabled }: {
  api: CustomerApi
  incidentId: number
  precheck?: Precheck
  onChange: (next: Precheck) => void
  disabled?: boolean
}) {
  const [target, setTarget] = useState<SheetTarget>()
  const [retry, setRetry] = useState<RetryState>({})
  const opened = useRef(new Set<number>())
  const items = useMemo(() => confirmableItems(precheck), [precheck])
  const open = useCallback((evidenceFileId: number, edit: boolean) => {
    const item = items.find((candidate) => candidate.evidenceFileId === evidenceFileId)
    if (item) opened.current.add(item.evidenceVersionId)
    setTarget({ evidenceFileId, edit })
  }, [items])
  useEffect(() => {
    if (target && items.some(({ evidenceFileId }) => evidenceFileId === target.evidenceFileId)) return
    const next = items.find((item) => item.confirmation === null && !opened.current.has(item.evidenceVersionId))
    if (next) open(next.evidenceFileId, false)
  }, [items, target, open])
  // 서류 칸 버튼과 확인 창 버튼이 같이 쓴다. 응답으로 상태를 바꾼 뒤 확인 창을 열어, 창이 읽는 중 화면부터 보여 주게 한다.
  const retryPrecheck = useCallback(async (evidenceFileId: number) => {
    setRetry({ busyId: evidenceFileId })
    try {
      onChange(await api.retryPrecheck(incidentId, evidenceFileId))
      open(evidenceFileId, false)
      setRetry({})
    } catch (issue) {
      setRetry({ errorId: evidenceFileId, error: customerApiMessage(issue) })
    }
  }, [api, incidentId, onChange, open])
  const current = target && items.find(({ evidenceFileId }) => evidenceFileId === target.evidenceFileId)
  const sheet = current && target ? <ConfirmationSheet key={`${current.evidenceFileId}:${current.evidenceVersionId}`}
    api={api} incidentId={incidentId} item={current} startEditing={target.edit} onChange={onChange} disabled={disabled}
    retrying={retry.busyId === current.evidenceFileId} retryError={retry.errorId === current.evidenceFileId ? retry.error : undefined}
    onRetry={() => retryPrecheck(current.evidenceFileId)}
    onClose={() => setTarget(undefined)} /> : null
  const controls = (evidenceFileId: number) => {
    const item = items.find((candidate) => candidate.evidenceFileId === evidenceFileId)
    return item ? <ConfirmationActions item={item} disabled={disabled} onOpen={(edit) => open(item.evidenceFileId, edit)}
      retrying={retry.busyId === item.evidenceFileId} error={retry.errorId === item.evidenceFileId ? retry.error : undefined}
      onRetry={() => void retryPrecheck(item.evidenceFileId)} /> : null
  }
  return { sheet, controls, items }
}

function ConfirmationActions({ item, onOpen, onRetry, retrying, error, disabled }: {
  item: PrecheckEvidence
  onOpen: (edit: boolean) => void
  onRetry: () => void
  retrying: boolean
  error?: string
  disabled?: boolean
}) {
  const label = documentLabel(item.documentType)
  if (item.confirmation) {
    return <div className="flex shrink-0 items-center gap-2">
      <span className="rounded-md bg-[#e0f5ee] px-2 py-1 text-xs font-bold text-[#146450]">확인</span>
      <button type="button" className={secondaryButton} disabled={disabled} aria-label={`${label} 수정`} onClick={() => onOpen(true)}>수정</button>
    </div>
  }
  if (item.status === 'UNAVAILABLE') {
    return <div className="flex shrink-0 flex-col items-end gap-1">
      <div className="flex items-center gap-2">
        <button type="button" className={secondaryButton} disabled={disabled || retrying} aria-label={`${label} 재시도`} onClick={onRetry}>
          {retrying ? '재시도 중' : '재시도'}
        </button>
        <button type="button" className={secondaryButton} disabled={disabled || retrying} aria-label={`${label} 직접 입력`} onClick={() => onOpen(false)}>직접 입력</button>
      </div>
      {error && <p role="alert" className="text-xs text-[#a23a19]">{error}</p>}
    </div>
  }
  return <button type="button" className={secondaryButton} disabled={disabled} aria-label={`${label} 내용 확인`} onClick={() => onOpen(false)}>내용 확인</button>
}

// 서류 칸이 따로 없는 화면용. 서류마다 한 줄(이름, 상태, 버튼)과 확인 창, 점검 문구를 같이 그린다.
export function DocumentConfirmations({ api, incidentId, precheck, onChange, disabled }: {
  api: CustomerApi
  incidentId: number
  precheck: Precheck
  onChange: (next: Precheck) => void
  disabled?: boolean
}) {
  const { sheet, controls, items } = useDocumentConfirmations({ api, incidentId, precheck, onChange, disabled })
  const mismatched = mismatchedDocuments(precheck)
  return <section aria-label="서류 내용 확인" className="space-y-3">
    {items.map((item) => <div key={item.evidenceFileId} className="space-y-2 rounded-2xl border border-[#e0e8ef] bg-white p-3">
      <div className="flex items-center justify-between gap-2">
        <h3 className="min-w-0 font-bold text-[#203b57]">{documentLabel(item.documentType)}</h3>
        {controls(item.evidenceFileId)}
      </div>
      {mismatched.filter(({ evidenceFileId }) => evidenceFileId === item.evidenceFileId)
        .map((notice) => <BlockedNotice key={notice.evidenceFileId} blocked={notice} />)}
    </div>)}
    <DocumentNotices precheck={precheck} />
    {sheet}
  </section>
}

// skipBlocked: 막힌 서류의 경고를 서류 칸에 따로 붙이는 화면에서는 여기서 또 보여 주지 않는다.
export function DocumentNotices({ precheck, skipBlocked }: { precheck: Precheck; skipBlocked?: boolean }) {
  const blocked = blockedDocuments(precheck)
  const confirmable = new Set(confirmableItems(precheck).map(({ evidenceFileId }) => evidenceFileId))
  const others = precheck.evidences.filter(({ evidenceFileId }) => !confirmable.has(evidenceFileId) && !blocked.some((item) => item.evidenceFileId === evidenceFileId))
  return <>
    {!skipBlocked && blocked.map((item) => <div key={item.evidenceFileId} className="space-y-2">
      <h3 className="font-bold text-[#203b57]">{documentLabel(item.documentType)}</h3>
      <BlockedNotice blocked={item} />
    </div>)}
    {others.map((item) => {
      return item.reasons.length + item.notices.length ? <div key={item.evidenceFileId} className="space-y-1 rounded-xl bg-[#f4f7fa] p-3 text-sm">
        {item.reasons.map(({ message }) => <p key={message}>{message}</p>)}
        {item.notices.map(({ message }) => <NoticeLine key={message} message={message} />)}
      </div> : null
    })}
  </>
}

// 막지 않고 알리는 안내를 경고 줄로 보여 준다.
function NoticeLine({ message }: { message: string }) {
  return <p className="flex items-start gap-1.5 text-sm font-semibold text-[#a23a19]">
    <span aria-hidden className="mt-0.5 flex size-4 shrink-0 items-center justify-center rounded-full border border-current text-[11px] leading-none">!</span>
    <span>{message}</span>
  </p>
}

function ConfirmationSheet({ api, incidentId, item, startEditing, onChange, disabled, retrying, retryError, onRetry, onClose }: {
  api: CustomerApi
  incidentId: number
  item: PrecheckEvidence
  startEditing: boolean
  onChange: (next: Precheck) => void
  disabled?: boolean
  retrying: boolean
  retryError?: string
  onRetry: () => Promise<void>
  onClose: () => void
}) {
  const label = documentLabel(item.documentType)
  return <Dialog.Root open onOpenChange={(next) => { if (!next) onClose() }}>
    <Dialog.Portal>
      <Dialog.Overlay className="fixed inset-0 z-40 bg-black/45" />
      <Dialog.Content aria-describedby={undefined}
        className={`${bottomSheet} space-y-3 p-4 pb-[max(16px,env(safe-area-inset-bottom))]`}>
        <ConfirmationForm api={api} incidentId={incidentId} item={item} label={label} startEditing={startEditing} onChange={onChange}
          disabled={disabled} retrying={retrying} retryError={retryError} onRetry={onRetry} onDone={onClose} />
      </Dialog.Content>
    </Dialog.Portal>
  </Dialog.Root>
}

function ConfirmationForm({ api, incidentId, item, label, startEditing, onChange, disabled, retrying, retryError, onRetry, onDone }: {
  api: CustomerApi
  incidentId: number
  item: PrecheckEvidence
  label: string
  startEditing: boolean
  onChange: (next: Precheck) => void
  disabled?: boolean
  retrying: boolean
  retryError?: string
  onRetry: () => Promise<void>
  onDone: () => void
}) {
  // 조회가 4초마다 새 값을 가져와도 사용자가 입력한 칸은 그대로 두려고, 고친 칸만 따로 들고 있다.
  // 서류가 다시 올라가면 evidenceVersionId가 바뀌어 창이 새로 시작한다.
  const [typed, setTyped] = useState<{ version: number; values: Values }>({ version: item.evidenceVersionId, values: {} })
  const [manual, setManual] = useState(false)
  const [editing, setEditing] = useState(startEditing)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const own = typed.version === item.evidenceVersionId ? typed.values : {}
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
      onDone()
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

  return <div className="space-y-3">
    <div className="flex items-start justify-between gap-3">
      <Dialog.Title className="font-bold text-[#203b57]">{reading ? label : `${label} 내용이 맞나요?`}</Dialog.Title>
      <Dialog.Close asChild><button type="button" className={`${secondaryButton} shrink-0`}>닫기</button></Dialog.Close>
    </div>
    {/* 배포 서버에서 읽기가 CHECKING에 오래 머문 적이 있어, 기다리지 않고 직접 입력할 길을 남긴다. */}
    {reading ? <div role="status" className="flex flex-col items-center gap-4 py-8 text-center">
      <WibiReading />
      <div className="space-y-1">
        <p className="font-bold text-[#203b57]">서류를 읽고 있어요</p>
        <p className={mutedText}>잠시만 기다려 주세요. 다 읽으면 내용을 보여 드릴게요.</p>
      </div>
      <button type="button" className={secondaryButton} onClick={() => setManual(true)}>직접 입력하기</button>
    </div> : <>
      {!confirmed && item.status === 'UNAVAILABLE' && <div className="flex items-center justify-between gap-3">
        <p className="text-sm font-semibold text-[#203b57]">서류를 자동으로 읽지 못했어요. 내용을 직접 입력해 주세요.</p>
        {/* 직접 입력하기를 눌렀던 창도 다시 읽는 중 화면으로 돌아가게 manual을 푼다. */}
        <button type="button" className={`${secondaryButton} shrink-0`} disabled={disabled || retrying || busy}
          onClick={() => { setManual(false); void onRetry() }}>{retrying ? '재시도 중' : '재시도'}</button>
      </div>}
      {retryError && <p role="alert" className="text-sm text-[#a23a19]">{retryError}</p>}
      {/* 점검 불가 안내는 바로 위 문구와 같은 말이라 창에서는 한 번만 보여 준다. */}
      {item.notices.filter(({ code }) => code !== 'AUTO_CHECK_UNAVAILABLE').map(({ message }) => <NoticeLine key={message} message={message} />)}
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
        ? <button type="button" className={secondaryButton} disabled={disabled} onClick={() => setEditing(true)}>수정</button>
        : <button type="button" className={primaryButton} disabled={busy || disabled || missing} onClick={() => void confirm()}>
          {busy ? '확인 중' : '확인'}
        </button>}
    </>}
  </div>
}
