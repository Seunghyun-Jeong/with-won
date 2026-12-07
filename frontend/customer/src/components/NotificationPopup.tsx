import * as Dialog from "@radix-ui/react-dialog";
import { useCallback, useEffect, useRef, useState } from "react";
import type { ApiNotification, CustomerApi } from "../customerApi";
import { Icon, button, secondary } from "./ui";

// 서버 푸시 채널이 없으므로 짧은 주기 폴링으로 새 보완 요청을 감지한다.
// 고객이 화면을 보고 있을 때만 의미가 있어 탭이 숨겨지면 멈춘다.
const POLL_MS = 15_000;
const POPUP_TYPES = new Set(["SUPPLEMENT_REQUEST"]);

type NotificationPopupProps = {
  api: CustomerApi;
  // 신청서 작성 중이거나 알림함을 보고 있을 때는 팝업이 방해만 되므로 띄우지 않는다.
  paused: boolean;
  onOpen: (incidentId: number) => void;
};

export function NotificationPopup({ api, paused, onOpen }: NotificationPopupProps) {
  const [current, setCurrent] = useState<ApiNotification>();
  const [busy, setBusy] = useState(false);
  // "나중에 보기"는 읽음 처리하지 않는다. 알림함에는 읽지 않음으로 남기고, 이번 접속 동안만 다시 띄우지 않는다.
  const dismissed = useRef(new Set<number>());

  const check = useCallback(
    async (signal: AbortSignal) => {
      try {
        const items = await api.recentNotifications(signal);
        // 최신순으로 오므로 가장 오래된 미확인 건부터 보여 준다. 여러 건이면 하나씩 차례로 뜬다.
        const next = [...items]
          .reverse()
          .find(
            (item) =>
              !item.read &&
              POPUP_TYPES.has(item.notificationType) &&
              !dismissed.current.has(item.notificationId),
          );
        if (!signal.aborted) setCurrent((shown) => shown ?? next);
      } catch {
        // 팝업은 보조 수단이다. 조회 실패는 조용히 넘기고 다음 주기에 다시 시도한다(알림함에서 오류를 보여 준다).
      }
    },
    [api],
  );

  useEffect(() => {
    if (paused) return;
    const controller = new AbortController();
    const run = () => {
      if (document.visibilityState === "visible") void check(controller.signal);
    };
    run();
    const timer = setInterval(run, POLL_MS);
    document.addEventListener("visibilitychange", run);
    return () => {
      controller.abort();
      clearInterval(timer);
      document.removeEventListener("visibilitychange", run);
    };
  }, [check, paused]);

  function later() {
    if (!current) return;
    dismissed.current.add(current.notificationId);
    setCurrent(undefined);
  }

  async function open() {
    if (!current || busy) return;
    setBusy(true);
    try {
      await api.readNotification(current.notificationId);
    } catch {
      // 읽음 처리에 실패해도 고객이 요청 내용을 확인하러 가는 것은 막지 않는다.
    } finally {
      setBusy(false);
    }
    dismissed.current.add(current.notificationId);
    setCurrent(undefined);
    if (current.incidentId !== null) onOpen(current.incidentId);
  }

  return (
    <Dialog.Root
      open={Boolean(current) && !paused}
      onOpenChange={(open) => {
        if (!open && !busy) later();
      }}
    >
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-40 bg-[#112544]/40" />
        <Dialog.Content className="fixed left-1/2 top-1/2 z-50 max-h-[85dvh] w-[calc(100%-40px)] max-w-md -translate-x-1/2 -translate-y-1/2 overflow-auto rounded-3xl bg-white p-6 shadow-xl">
          <p className="text-sm font-bold text-[#0067ac]">보완 요청이 도착했어요</p>
          <Dialog.Title className="mt-1 pr-8 text-xl font-bold text-[#152b4d]">
            {current?.title}
          </Dialog.Title>
          <Dialog.Description className="mt-4 whitespace-pre-wrap text-sm leading-7 break-keep text-[#345071]">
            {current?.message}
          </Dialog.Description>
          <div className="mt-6 space-y-2">
            <button type="button" className={button} disabled={busy} onClick={() => void open()}>
              {current?.incidentId !== null ? "요청 내용 확인하기" : "확인"}
            </button>
            <button type="button" className={`${secondary} w-full`} disabled={busy} onClick={later}>
              나중에 보기
            </button>
          </div>
          <Dialog.Close
            aria-label="닫기"
            disabled={busy}
            className="absolute right-3 top-3 flex min-h-11 min-w-11 items-center justify-center rounded-xl text-[#345071] focus-visible:ring-2"
          >
            <Icon name="close" />
          </Dialog.Close>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
