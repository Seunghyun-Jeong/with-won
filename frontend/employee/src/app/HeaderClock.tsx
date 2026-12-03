"use client";

import { useEffect, useState } from "react";

const date = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit", weekday: "short",
});
const time = new Intl.DateTimeFormat("en-GB", {
  timeZone: "Asia/Seoul", hour: "2-digit", minute: "2-digit",
});

export default function HeaderClock() {
  const [now, setNow] = useState<Date>();
  useEffect(() => {
    const update = () => setNow(new Date());
    const initial = setTimeout(update, 0);
    const timer = setInterval(update, 1000);
    return () => { clearTimeout(initial); clearInterval(timer); };
  }, []);
  return (
    <time dateTime={now?.toISOString()}>
      {now ? date.format(now) : "—"}{"  "}
      <span>{now ? time.format(now) : ""}</span>
    </time>
  );
}
