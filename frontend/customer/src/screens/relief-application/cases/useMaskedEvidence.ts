import { useEffect, useState } from 'react'
import { customerApiMessage, maskedCopyReason, type ApiEvidence, type CustomerApi } from '@/customerApi'

const POLL_INTERVAL_MS = 3_000
// 3초 간격으로 20번, 약 1분을 기다려 보고 그래도 사본이 없으면 멈추고 사용자가 다시 확인하게 한다.
const MAX_ATTEMPTS = 20

export type MaskedEvidenceState =
  | { status: 'loading' }
  | { status: 'reading'; stopped: boolean }
  | { status: 'unavailable' }
  | { status: 'error'; message: string }
  | { status: 'ready'; url: string; type: string; masked: boolean; text?: string | null }

export function decodeEvidenceText(bytes: Uint8Array) {
  const [first, second] = bytes
  const encodings = first === 0xff && second === 0xfe ? ['utf-16le']
    : first === 0xfe && second === 0xff ? ['utf-16be']
      : ['utf-8', 'euc-kr']
  for (const encoding of encodings) {
    try {
      return new TextDecoder(encoding, { fatal: true }).decode(bytes)
    } catch {
      // KakaoTalk exports can use UTF-8 or the Windows Korean code page.
    }
  }
  return null
}

// 서버가 주는 개인정보 가린 사본을 받는다. 사본이 아직 없으면(읽는 중) 원본으로 대신하지 않고 기다리며 다시 받는다.
export function useMaskedEvidence(api: CustomerApi, incidentId: number, file: ApiEvidence) {
  const [state, setState] = useState<MaskedEvidenceState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    let active = true
    let url: string | undefined
    let timer: ReturnType<typeof setTimeout> | undefined
    const controller = new AbortController()
    void (async () => {
      for (let tries = 1; ; tries++) {
        try {
          const { blob, masked } = await api.maskedContent(incidentId, file.evidenceFileId, controller.signal)
          if (!active) return
          const isText = blob.type.startsWith('text/plain') || /\.txt$/i.test(file.originalName ?? '')
          const text = isText ? decodeEvidenceText(new Uint8Array(await blob.arrayBuffer())) : undefined
          if (!active) return
          url = URL.createObjectURL(blob)
          setState({ status: 'ready', url, type: blob.type, masked, text })
          return
        } catch (error: unknown) {
          if (!active) return
          const reason = await maskedCopyReason(error)
          if (!active) return
          if (reason === 'UNAVAILABLE') return setState({ status: 'unavailable' })
          if (reason !== 'READING') return setState({ status: 'error', message: customerApiMessage(error) })
          if (tries >= MAX_ATTEMPTS) return setState({ status: 'reading', stopped: true })
          setState({ status: 'reading', stopped: false })
          await new Promise((resolve) => { timer = setTimeout(resolve, POLL_INTERVAL_MS) })
        }
      }
    })()
    return () => { active = false; controller.abort(); clearTimeout(timer); if (url) URL.revokeObjectURL(url) }
  }, [api, incidentId, file, attempt])

  return { state, retry: () => { setState({ status: 'loading' }); setAttempt((value) => value + 1) } }
}
