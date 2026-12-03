import { useEffect, useState } from 'react'
import { customerApiMessage, type ApiNotification, type CustomerApi } from '@/customerApi'
import { useNavigation } from '@/navigation'
import { HistoryFacts, HistoryLayout, HistoryLink, historySecondary } from './HistoryLayout'
import { caseDate } from './caseHistory'

export default function CustomerNotificationsScreen({ api, onIncident }: {
  api: CustomerApi
  onIncident: (id: number) => void
}) {
  const { back } = useNavigation()
  const [items, setItems] = useState<ApiNotification[]>()
  const [selected, setSelected] = useState<ApiNotification>()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [retry, setRetry] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    setError('')
    api.notifications(controller.signal).then(setItems).catch((error: unknown) => {
      if (!controller.signal.aborted) setError(customerApiMessage(error))
    })
    return () => controller.abort()
  }, [api, retry])

  async function open(item: ApiNotification) {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      if (!item.read) await api.readNotification(item.notificationId)
      setItems((previous) => previous?.map((entry) => entry.notificationId === item.notificationId ? { ...entry, read: true } : entry))
      setSelected(item)
    } catch (error) {
      setError(customerApiMessage(error))
    } finally {
      setBusy(false)
    }
  }

  async function readAll() {
    setBusy(true)
    setError('')
    try {
      await api.readAllNotifications()
      setItems((previous) => previous?.map((item) => ({ ...item, read: true })))
    } catch (error) {
      setError(customerApiMessage(error))
    } finally {
      setBusy(false)
    }
  }

  return <HistoryLayout title="알림" heading={selected?.title ?? '신청 알림'}
    onBack={() => selected ? setSelected(undefined) : back()}>
    {error && <div role="alert" className="space-y-2 text-sm">
      <p>{error}</p>
      <button className={historySecondary} onClick={() => setRetry((value) => value + 1)}>다시 조회</button>
    </div>}
    {selected ? <>
      <p className="whitespace-pre-wrap text-sm">{selected.message}</p>
      <HistoryFacts rows={[[ '받은 날짜', caseDate(selected.createdAt, true) ]]} />
      {selected.incidentId !== null && <button className={historySecondary}
        onClick={() => onIncident(selected.incidentId!)}>신청 내역 보기</button>}
    </> : <>
      {items?.some(({ read }) => !read) && <button className={historySecondary} disabled={busy}
        onClick={readAll}>모두 읽음 처리</button>}
      {!items && !error && <p role="status">알림을 불러오고 있어요.</p>}
      {items?.length === 0 && <p>받은 알림이 없어요.</p>}
      {items?.map((item) => <HistoryLink key={item.notificationId} title={item.title}
        detail={`${item.read ? '읽음' : '읽지 않음'} · ${caseDate(item.createdAt, true)}`} onClick={() => void open(item)} />)}
    </>}
  </HistoryLayout>
}
