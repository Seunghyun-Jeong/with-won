import axios from 'axios'
import { useCallback, useEffect, useState } from 'react'

const api = axios.create({ baseURL: '/api/v1/auth', timeout: 10000 })
const localAuthApi = axios.create({ baseURL: '/__withwon_local_auth', timeout: 10000 })
const localAuthEnabled = import.meta.env.DEV && import.meta.env.WITHWON_LOCAL_AUTH === true &&
  ['localhost', '127.0.0.1', '[::1]'].includes(location.hostname)
const sessionKey = 'withwon-customer-session'

type SessionToken = { accessToken: string; expiresAt: number }

type SessionProfile = { name: string; loginId: string }

type SessionResponse = {
  userId: number
  role: string
  profile: SessionProfile
  idleExpiresAt?: string
}

type CustomerSession = SessionToken & { userId: number; profile: SessionProfile }

type LoginResponse = { accessToken: string; expiresIn: number; role: string }

function readToken(): SessionToken | null {
  try {
    const token = JSON.parse(sessionStorage.getItem(sessionKey) ?? 'null') as SessionToken | null
    if (typeof token?.accessToken === 'string' && token.accessToken && token.expiresAt > Date.now()) return token
  } catch {
    // Session storage is optional when the browser disallows it.
  }
  return null
}

function storeToken(token: SessionToken | null) {
  try {
    if (token) sessionStorage.setItem(sessionKey, JSON.stringify(token))
    else sessionStorage.removeItem(sessionKey)
  } catch {
    // The in-memory session still works.
  }
}

function authorization(accessToken: string) {
  return { Authorization: `Bearer ${accessToken}` }
}

function sessionApi(accessToken: string) {
  if (!accessToken.startsWith('local-demo.')) return api
  if (!localAuthEnabled) throw new Error('Local session is unavailable')
  return localAuthApi
}

async function verifySession(token: SessionToken, signal: AbortSignal): Promise<CustomerSession> {
  const { data } = await sessionApi(token.accessToken).get<SessionResponse>('/session', {
    headers: authorization(token.accessToken),
    signal,
  })
  if (data?.role !== 'CUSTOMER' || !Number.isSafeInteger(data.userId) ||
      typeof data.profile?.name !== 'string' || !data.profile.name.trim() ||
      typeof data.profile.loginId !== 'string' || !data.profile.loginId.trim()) {
    throw new Error('Invalid customer session')
  }
  // The backend serializes its UTC clock as a LocalDateTime without an offset.
  const idleExpiry = Date.parse(`${data.idleExpiresAt ?? ''}Z`)
  const expiresAt = Math.min(token.expiresAt, Number.isNaN(idleExpiry) ? Infinity : idleExpiry)
  if (expiresAt <= Date.now()) throw new Error('Expired customer session')
  return {
    accessToken: token.accessToken,
    expiresAt,
    userId: data.userId,
    profile: { ...data.profile, name: data.profile.name.trim() },
  }
}

export function loginErrorMessage(error: unknown) {
  const status = axios.isAxiosError(error) ? error.response?.status : undefined
  if (status === 401 || status === 403) return '아이디와 비밀번호를 다시 확인해 주세요.'
  if (status === 429) return '로그인 시도가 많아요. 잠시 후 다시 시도해 주세요.'
  return '로그인 서버에 연결하지 못했어요. 잠시 후 다시 시도해 주세요.'
}

export function useCustomerSession() {
  const [savedToken] = useState(readToken)
  const [checking, setChecking] = useState(Boolean(savedToken))
  const [session, setSession] = useState<CustomerSession | null>(null)

  useEffect(() => {
    if (!savedToken) {
      storeToken(null)
      return
    }
    const controller = new AbortController()
    verifySession(savedToken, controller.signal)
      .then((customer) => {
        if (controller.signal.aborted) return
        storeToken({ accessToken: customer.accessToken, expiresAt: customer.expiresAt })
        setSession(customer)
      })
      .catch(() => {
        if (!controller.signal.aborted) storeToken(null)
      })
      .finally(() => {
        if (!controller.signal.aborted) setChecking(false)
      })
    return () => controller.abort()
  }, [savedToken])

  useEffect(() => {
    if (!session) return
    const expire = () => {
      if (Date.now() < session.expiresAt) return
      storeToken(null)
      setSession(null)
    }
    const timer = window.setTimeout(expire, session.expiresAt - Date.now())
    document.addEventListener('visibilitychange', expire)
    return () => {
      window.clearTimeout(timer)
      document.removeEventListener('visibilitychange', expire)
    }
  }, [session])

  async function login(loginId: string, password: string, signal: AbortSignal) {
    const loginApi = localAuthEnabled && loginId === 'withwon' ? localAuthApi : api
    const { data } = await loginApi.post<LoginResponse>('/customer/login', { loginId, password }, { signal })
    if (data?.role !== 'CUSTOMER' || typeof data.accessToken !== 'string' || !data.accessToken ||
        !Number.isFinite(data.expiresIn) || data.expiresIn <= 0) {
      throw new Error('Invalid login response')
    }
    const customer = await verifySession({
      accessToken: data.accessToken,
      expiresAt: Date.now() + data.expiresIn * 1000,
    }, signal)
    signal.throwIfAborted()
    storeToken({ accessToken: customer.accessToken, expiresAt: customer.expiresAt })
    setSession(customer)
  }

  async function logout() {
    storeToken(null)
    setSession(null)
    if (session) await sessionApi(session.accessToken).post('/logout', null, { headers: authorization(session.accessToken) })
  }

  const expire = useCallback((accessToken: string) => {
    setSession((current) => {
      if (current?.accessToken !== accessToken) return current
      storeToken(null)
      return null
    })
  }, [])

  return { checking, session, login, logout, expire }
}
