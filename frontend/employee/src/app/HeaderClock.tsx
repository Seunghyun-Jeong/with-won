"use client";
import {useState, useEffect} from "react";

export default function HeaderClock() {
    const [now, setNow] = useState<Date | null>(null);
    useEffect(() => {
        const timer = setInterval(() => setNow(new Date()), 1000);
        return () => clearInterval(timer);
    }, []);
    return <time>{now ? now.toLocaleString("ko-KR", { timeZone: "Asia/Seoul" }) : "-"}</time>;
}