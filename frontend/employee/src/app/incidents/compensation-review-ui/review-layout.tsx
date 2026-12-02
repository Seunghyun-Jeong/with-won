import Link from "next/link";
import type { ReactNode } from "react";
import styles from "../../page.module.css";
import application from "../compensation-application-ui/compensation-application.module.css";
import { CaseBanner, InfoCard, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import css from "./compensation-review.module.css";

export const primary = `${styles.primary} ${application.primary}`;
export const secondary = `${styles.button} ${application.secondary}`;
export const danger = `${styles.danger} ${application.primary} ${css.danger}`;

export type ReviewItem = readonly [label: string, value: string];

export function Panel({ title, items, children }: { title: string; items?: readonly ReviewItem[]; children?: ReactNode }) {
  return <section className={`${work.panel} ${application.panel}`}>
    <h2>{title}</h2>
    {items?.map(([label, value]) => <InfoCard key={label} label={label} description={value} />)}
    {children}
  </section>;
}

export function Page({ trail, title, description, actions, note, children, caseNumber }: {
  trail: string; title: string; description: string; actions: ReactNode; note?: string; children: ReactNode; caseNumber?: string;
}) {
  return <main className={`${styles.main} ${work.compactPage} ${application.page}`} data-confirm={!!note || undefined}>
    <WorkspaceTitle trail={<span className={application.trail}>{trail}</span>} title={title} description={description} />
    <CaseBanner number={caseNumber} subtitle="김○○ · 담당 직원 검토" />
    {children}
    {note && <p className={application.note}>{note}</p>}
    <div className={`${styles.actions} ${application.actions} ${css.actions}`}>{actions}</div>
  </main>;
}

export function Back({ href, children }: { href: string; children: ReactNode }) {
  return <Link className={secondary} href={href}>{children}</Link>;
}
