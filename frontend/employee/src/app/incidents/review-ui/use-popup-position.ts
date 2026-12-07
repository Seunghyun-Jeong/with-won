import { useLayoutEffect, type RefObject } from "react";

// 팝업이 줄 오른쪽에서 열리면 화면 밖으로 나가서, 열릴 때 위치를 재서 화면 안으로 옮긴다.
export function usePopupPosition(popupRef: RefObject<HTMLElement | null>, open: boolean) {
  useLayoutEffect(() => {
    const popup = popupRef.current;
    if (!popup) return;
    // 팝업이 모바일 viewport를 넓혀 innerWidth가 커지므로, 팝업을 숨기고 화면 폭을 읽는다.
    popup.style.display = "none";
    const viewportWidth = document.documentElement.clientWidth;
    popup.style.display = "";
    popup.style.left = "0px";
    const { left, right } = popup.getBoundingClientRect();
    const shift = Math.max(Math.min(0, viewportWidth - 16 - right), 16 - left);
    popup.style.left = `${shift}px`;
  }, [popupRef, open]);
}
