"use client";

import { useEffect, useState } from "react";
import { isDemo } from "./employee-service";

const date = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit", weekday: "short",
});
const time = new Intl.DateTimeFormat("en-GB", {
  timeZone: "Asia/Seoul", hour: "2-digit", minute: "2-digit",
});

export default function HeaderClock() {
  const [now, setNow] = useState<Date>();
  useEffect(() => {
    if (isDemo) return;
    const update = () => setNow(new Date());
    const initial = setTimeout(update, 0);
    const timer = setInterval(update, 1000);
    return () => { clearTimeout(initial); clearInterval(timer); };
  }, []);
  return (
    <time dateTime={isDemo ? "2026-12-07T16:00:00+09:00" : now?.toISOString()}>
      {isDemo ? "2026.12.07 (월)" : now ? date.format(now) : "—"}{"  "}
      <span>{isDemo ? "16:00" : now ? time.format(now) : ""}</span>
    </time>
  );
}
