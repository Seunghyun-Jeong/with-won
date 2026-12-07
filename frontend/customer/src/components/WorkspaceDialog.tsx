import * as Dialog from '@radix-ui/react-dialog'
import { useRef } from 'react'
import type { ModalId } from '../navigation'
import { Icon, button, secondary } from './ui'

const consentDescription = '적용 버전: 승인 전 · 검토용 초안. PDF에 제공된 동의서 미리보기입니다. 실제 동의서가 아니며 개인정보 수집, 외부 AI 처리 또는 금융기관 접수가 이루어지지 않습니다.'

const dialogCopy = {
  resumeDraft: {
    title: '임시저장한 신청서를 이어서 작성할까요?',
    description: '가장 최근에 임시저장한 신청서가 있어요. 새로 작성한 신청서를 임시저장하면 기존 임시저장본이 바뀌어요.',
  },
  exit: {
    title: '작성 화면을 나갈까요?',
    description: '임시 저장하면 작성하던 단계부터 다시 시작할 수 있어요. 저장하지 않고 나가면 이 신청의 임시저장본도 지워져요.',
  },
  logout: {
    title: '로그아웃하시겠어요?',
    description: '로그아웃하면 홈 화면으로 돌아가요.',
  },
  official: {
    title: '보이스피싱 피해 대응 안내',
    description: '피해가 진행 중이라면 즉시 112에 신고하고 송금한 은행에 지급정지를 요청하세요. 금융감독원 1332에서도 상담을 받을 수 있어요.',
  },
  prepare: {
    title: '신청 전 필수 서류 안내',
    description: '피해구제신청서, 사건사고사실확인원, 신분증 사본을 준비해 주세요. 공식 제출 기준과 세부 내용은 해당 금융회사 또는 경찰서에 확인해 주세요.',
  },
  privacy: { title: '개인(신용)정보 수집·이용 동의서', description: consentDescription },
  ai: { title: '외부 AI 처리 동의', description: consentDescription },
  pledge: { title: '신청 확약 전문', description: consentDescription },
  previous: {
    title: '이체 내역 확인 자료',
    description: '처리 완료 · 2026.11.26 제출. 피해 거래를 확인할 수 있는 자료가 필요했어요. 제출한 자료: 사건사고사실확인원.pdf',
  },
} satisfies Record<Exclude<ModalId, ''>, { title: string; description: string }>

type WorkspaceDialogProps = {
  modal: ModalId
  onClose: () => void
  persist: () => Promise<boolean>
  busy?: boolean
  exitApplication: () => void
  discardApplication: () => void
  canSaveOnExit: boolean
  onLogout: () => void
  onResumeDraft: () => void
  onStartNew: () => void
  draftStage: string
}

export function WorkspaceDialog({ modal, onClose, persist, busy, exitApplication, discardApplication, canSaveOnExit,
  onLogout, onResumeDraft, onStartNew, draftStage }: WorkspaceDialogProps) {
  const opener = useRef<HTMLElement | null>(null)
  const copy = modal ? dialogCopy[modal] : undefined
  let actions = <Dialog.Close className={button}>확인하고 돌아가기</Dialog.Close>

  switch (modal) {
    case 'resumeDraft':
      actions = (
        <>
          <button type="button" className={button} disabled={busy} onClick={onResumeDraft}>
            {busy ? '신청서를 불러오고 있어요' : '이어서 작성'}
          </button>
          <button type="button" className={`${secondary} w-full disabled:opacity-60`} disabled={busy} onClick={onStartNew}>
            새로 작성
          </button>
        </>
      )
      break
    case 'exit':
      actions = (
        <>
          {canSaveOnExit && <button
            type="button"
            className={button}
            disabled={busy}
            onClick={async () => {
              if (await persist()) exitApplication()
            }}
          >
            임시 저장하고 나가기
          </button>}
          <Dialog.Close className={`${secondary} w-full`}>계속 작성</Dialog.Close>
          <button type="button" className="min-h-11 w-full text-sm font-semibold text-[#8a2634]" disabled={busy} onClick={discardApplication}>
            저장하지 않고 나가기
          </button>
        </>
      )
      break
    case 'logout':
      actions = (
        <div className="grid grid-cols-2 gap-2">
          <Dialog.Close className={secondary}>취소</Dialog.Close>
          <button type="button" className={button} onClick={onLogout}>로그아웃</button>
        </div>
      )
      break
  }

  return (
    <Dialog.Root
      open={!!modal}
      onOpenChange={(open) => {
        if (!open && !busy) onClose()
      }}
    >
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-40 bg-[#112544]/40" />
        <Dialog.Content
          className="fixed left-1/2 top-1/2 z-50 max-h-[85dvh] w-[calc(100%-40px)] max-w-md -translate-x-1/2 -translate-y-1/2 overflow-auto rounded-3xl bg-white p-6 shadow-xl"
          onOpenAutoFocus={() => {
            const focused = document.activeElement
            opener.current = focused instanceof HTMLElement ? focused : null
          }}
          onCloseAutoFocus={(event) => {
            if (!opener.current?.isConnected) return
            event.preventDefault()
            opener.current.focus({ preventScroll: true })
          }}
        >
          <Dialog.Title className="pr-8 text-xl font-bold break-keep text-[#152b4d]">
            {copy?.title}
          </Dialog.Title>
          <Dialog.Description className="mt-4 text-sm leading-7 break-keep text-[#345071]">
            {modal === 'exit' && !canSaveOnExit ? '지금 나가면 이 신청의 작성이 중단돼요.' : copy?.description}
          </Dialog.Description>
          {modal === 'exit' && canSaveOnExit && <p className="mt-2 text-sm font-semibold text-[#152b4d]">{draftStage}</p>}
          {modal === 'privacy' && (
            <div className="my-4 space-y-3 text-sm leading-6 text-[#345071]">
              <h3 className="font-bold">수집·이용 목적</h3>
              <p>신청인과 피해 거래를 확인하고, 피해구제·자율배상 신청을 심사해요.</p>
              <h3 className="font-bold">수집·이용 항목</h3>
              <p>성명, 생년월일, 연락처, 피해 거래 정보, 사고 내용 및 증빙</p>
              <h3 className="font-bold">동의 거부 권리와 영향</h3>
              <p>
                동의를 거부할 수 있습니다. 동의가 필요한 정보의 처리를 거부하면 해당 신청의 온라인
                접수가 제한될 수 있습니다.
              </p>
            </div>
          )}
          <div className="mt-6 space-y-2">{actions}</div>
          <Dialog.Close
            aria-label="닫기"
            disabled={modal === 'resumeDraft' && busy}
            className="absolute right-3 top-3 flex min-h-11 min-w-11 items-center justify-center rounded-xl text-[#345071] focus-visible:ring-2"
          >
            <Icon name="close" />
          </Dialog.Close>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  )
}
