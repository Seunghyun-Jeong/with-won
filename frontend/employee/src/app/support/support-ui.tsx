import Image from "next/image";
import Link from "next/link";
import type { ReactNode } from "react";
import { WorkspaceTitle } from "../incidents/workspace";
import styles from "../page.module.css";
import css from "./support.module.css";

const iconSizes = {
  back: 14, arrow: 16, "arrow-header": 18, "arrow-white": 16, external: 16,
  "external-guide": 15, "external-white": 15, "external-notice": 20, "external-site": 14,
  info: 20, link: 17, search: 18, "search-white": 16, spark: 23, "spark-white": 16,
} as const;

type IconName = keyof typeof iconSizes;

export function Icon({ name }: { name: IconName }) {
  const size = iconSizes[name];
  return <Image src={`/figma/support/${name}.svg`} alt="" width={size} height={size} unoptimized />;
}

export function SupportLink({ href, children, icon, leading = false, external = false, primary = false, label }: {
  href: string; children: ReactNode; icon?: IconName; leading?: boolean; external?: boolean; primary?: boolean; label?: string;
}) {
  const className = primary ? styles.primary : styles.button;
  const content = <>{leading && icon && <Icon name={icon} />}{children}{!leading && icon && <Icon name={icon} />}</>;
  return external
    ? <a href={href} className={className} aria-label={label} target="_blank" rel="noopener noreferrer">{content}</a>
    : <Link href={href} className={className} data-leading={leading || undefined}>{content}</Link>;
}

export function SupportPage({ title, description, trail = "전문가 시스템", actions, children }: {
  title: string; description: string; trail?: string; actions?: ReactNode; children: ReactNode;
}) {
  return <main className={`${styles.main} ${css.page}`}>
    <WorkspaceTitle title={title} trail={trail} description={description}>
      <div className={css.actions}>{actions ?? <SupportLink href="/" icon="back" leading>사건 목록</SupportLink>}</div>
    </WorkspaceTitle>
    {children}
  </main>;
}

export function Panel({ title, description, aside, children }: {
  title: string; description?: string; aside?: ReactNode; children: ReactNode;
}) {
  return <section className={css.panel}>
    <header className={css.panelHeading}>
      <div><h2>{title}</h2>{description && <p>{description}</p>}</div>{aside}
    </header>
    {children}
  </section>;
}
