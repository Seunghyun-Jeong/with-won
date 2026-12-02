import Image from "next/image";
import type { ReactNode } from "react";
import css from "./review.module.css";

const icons = {
  alert: 19, arrow: 16, audio: 22, back: 14, checked: 12, close: 16, document: 22,
  image: 22, info: 20, locate: 16, next: 16, "next-muted": 16, play: 16, spark: 21,
} as const;

export function ReviewIcon({ name }: { name: keyof typeof icons }) {
  return <Image src={`/figma/analysis/${name}.svg`} alt="" width={icons[name]} height={icons[name]} unoptimized />;
}

export function Tag({ children, tone = "blue" }: { children: ReactNode; tone?: "blue" | "amber" | "green" | "red" | "purple" | "neutral" }) {
  return <span className={css.tag} data-tone={tone}>{children}</span>;
}
