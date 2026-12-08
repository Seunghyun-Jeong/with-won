import Link from "next/link";
import type { ReactNode } from "react";
import styles from "../page.module.css";
import work from "./workspace.module.css";

export function WorkspaceTitle({ trail, title, description, children }: {
  trail?: ReactNode; title: string; description?: string; children?: ReactNode;
}) {
  return <header className={work.heading}>
    <div>{trail && <div className={styles.eyebrow}>{trail}</div>}<h1>{title}</h1>{description && <p>{description}</p>}</div>
    {children}
  </header>;
}

export function CaseBanner({ number = "RF-2026-0125", subtitle, state }: {
  number?: string; subtitle: string; state?: string;
}) {
  return <div className={state ? work.caseBanner : work.compactBanner}>
    <div><strong>{number}</strong><p>{subtitle}</p></div>{state && <b aria-live="polite">{state}</b>}
  </div>;
}

export function InfoCard({ label, description, status, active }: {
  label: string; description: string; status?: string; active?: boolean;
}) {
  return <div className={work.infoCard} data-active={active || undefined}>
    <strong>{label}</strong><p>{description}</p>{status && <b aria-live="polite">{status}</b>}
  </div>;
}

export function ActionLink({ href, children, primary = false }: {
  href: string; children: ReactNode; primary?: boolean;
}) {
  return <Link href={href} className={primary ? styles.primary : styles.button}>{children}</Link>;
}

export function TextLink({ href, children }: { href: string; children: ReactNode }) {
  return <Link href={href} className={work.textLink}>{children}</Link>;
}

export function MoreActions({ children, label = "더보기" }: { children: ReactNode; label?: string }) {
  return <details className={work.moreActions}>
    <summary>{label}</summary>
    <div>{children}</div>
  </details>;
}
