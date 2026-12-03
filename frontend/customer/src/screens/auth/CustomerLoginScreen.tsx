import { useEffect, useRef, useState, type FormEvent } from 'react'
import { ScreenLayout, WithWonLogo } from '@/components/ScreenLayout'
import { button, field } from '@/components/ui'
import { loginErrorMessage } from '@/customerSession'
import { useNavigation } from '@/navigation'

type CustomerLoginScreenProps = {
  checking: boolean
  onLogin: (loginId: string, password: string, signal: AbortSignal) => Promise<void>
}

const accountLinks = [
  { label: '회원가입', screen: 'signup' },
  { label: 'ID 찾기', screen: 'findId' },
  { label: '비밀번호 찾기', screen: 'resetPassword' },
] as const

export function CustomerLoginScreen({ checking, onLogin }: CustomerLoginScreenProps) {
  const { go } = useNavigation()
  const [loginId, setLoginId] = useState('')
  const [password, setPassword] = useState('')
  const [visible, setVisible] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const request = useRef<AbortController | null>(null)

  useEffect(() => () => request.current?.abort(), [])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (request.current || checking || !loginId.trim() || !password) return
    const controller = new AbortController()
    request.current = controller
    setError('')
    setBusy(true)
    try {
      await onLogin(loginId.trim(), password, controller.signal)
    } catch (error) {
      if (!controller.signal.aborted) setError(loginErrorMessage(error))
    } finally {
      request.current = null
      if (!controller.signal.aborted) setBusy(false)
    }
  }

  return (
    <ScreenLayout title="로그인" hideScrollbar>
      <div className="mt-3 rounded-[24px] border border-[#dce8f6] bg-white px-5 pt-6 pb-4 min-[390px]:px-6">
        <WithWonLogo />
        <h2 className="mt-2 text-[25px] leading-tight font-bold">아이디 로그인</h2>
        <p className="mt-2 text-sm leading-relaxed break-keep text-[#435970]">발급받은 WithWon 계정으로 로그인해 주세요.</p>

        <form className="mt-6 space-y-4" onSubmit={submit} aria-busy={busy}>
          <div>
            <label htmlFor="customer-login-id" className="block text-sm font-bold">아이디</label>
            <input
              id="customer-login-id"
              name="username"
              className={`${field} min-h-12`}
              autoComplete="username"
              autoCapitalize="none"
              spellCheck={false}
              maxLength={80}
              placeholder="아이디를 입력해 주세요"
              required
              value={loginId}
              onChange={(event) => { setLoginId(event.target.value); setError('') }}
            />
          </div>
          <div>
            <label htmlFor="customer-login-password" className="block text-sm font-bold">비밀번호</label>
            <div className="relative">
              <input
                id="customer-login-password"
                name="password"
                type={visible ? 'text' : 'password'}
                className={`${field} min-h-12 pr-14`}
                autoComplete="current-password"
                autoCapitalize="none"
                spellCheck={false}
                placeholder="비밀번호 입력"
                required
                value={password}
                onChange={(event) => { setPassword(event.target.value); setError('') }}
              />
              <button
                type="button"
                aria-label={visible ? '비밀번호 숨기기' : '비밀번호 표시'}
                onClick={() => setVisible(!visible)}
                className="absolute right-1 bottom-0.5 min-h-11 min-w-11 rounded-lg text-sm font-bold text-[#245b91] focus-visible:outline-2 focus-visible:outline-[#2263a4]"
              >
                {visible ? '숨김' : '보기'}
              </button>
            </div>
          </div>
          {error && <p role="alert" className="text-sm break-keep text-[#a72533]">{error}</p>}
          <button type="submit" className={button} disabled={busy || checking || !loginId.trim() || !password}>
            {busy ? '로그인 중' : '로그인'}
          </button>
        </form>

        <nav aria-label="계정 도움말" className="mt-4 grid grid-cols-[1fr_1fr_1.35fr] divide-x divide-[#dce8f6] border-t border-[#dce8f6] pt-2">
          {accountLinks.map(({ label, screen }) => (
            <button key={screen} type="button" onClick={() => go(screen)} className="min-h-11 px-1 text-sm font-bold break-keep text-[#245b91] hover:bg-[#f3f7ff] focus-visible:outline-2 focus-visible:outline-[#2263a4]">
              {label}
            </button>
          ))}
        </nav>
      </div>
    </ScreenLayout>
  )
}
