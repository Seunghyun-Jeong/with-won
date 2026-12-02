"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { analysisHref } from "./analysis-routes";
import { caseReviewHref, completedCasesHref, dailyWorkHref, periodicReportHref } from "./case-review-routes";
import { compensationApplicationHref } from "./compensation-application-routes";
import { damageReviewHref } from "./damage-review-routes";
import { isDemo } from "./employee-service";
import { employeeMenu } from "./figma-links";
import styles from "./page.module.css";
import { supplementHref } from "./supplement-routes";
import { supportContactsHref, supportHref, supportSections } from "./support-routes";

const menuIndexByArea = new Map([
  ["analysis", 1],
  ["supplements", 2],
  ["damage-review", 3],
  ["refund-review", 3],
  ["compensation-application", 4],
  ["compensation-review", 4],
  ["case-review", 5],
]);
const departmentPages = new Set([completedCasesHref, dailyWorkHref, periodicReportHref]);
const expertSections = ["guidelines", "law", "permissions", "sites"] as const;

export function EmployeeMenu() {
  const pathname = usePathname();
  const area = pathname.split("/")[3];
  const active = pathname.startsWith("/support/") ? undefined : departmentPages.has(pathname) ? 5 : menuIndexByArea.get(area) ?? 0;
  const incidentId = /^\/incidents\/(\d+)(?:\/|$)/.exec(pathname)?.[1] ?? (isDemo ? "125" : undefined);
  const incidentLinks = [analysisHref, supplementHref, damageReviewHref, compensationApplicationHref, caseReviewHref].map((buildHref) =>
    incidentId ? buildHref(incidentId) : "/incidents/mine",
  );
  const shellArea = active === 5 ? "case-review" : active === 4 ? "compensation-application" : active === 3 ? "damage-review" : active === 2 ? "supplements" : undefined;
  return <div className={styles.menu} data-area={shellArea}>
    {employeeMenu.map(([label, href], index) => (
      <Link key={href} href={incidentLinks[index - 1] ?? href} className={index === active ? styles.activeNavLink : undefined}
        aria-current={index === active ? "true" : undefined}>
        <span>{String(index + 1).padStart(2, "0")}</span>{label}
      </Link>
    ))}
  </div>;
}

export function SupportMenu() {
  const pathname = usePathname();
  const faq = supportHref("faq");
  const faqEntry = pathname === faq || pathname === "/" ? faq : `${faq}?returnTo=${encodeURIComponent(pathname)}`;
  return <>
    <section className={styles.expertMenu} data-support={pathname.startsWith("/support/") || undefined}>
      <h2>전문가 시스템</h2>
      {expertSections.map((section) => {
        const href = supportHref(section);
        const selected = pathname === href || (section === "permissions" && pathname === supportHref("retention"));
        return <Link key={section} href={href} data-selected={selected || undefined}
          aria-current={pathname === href ? "page" : undefined}>{supportSections[section]}</Link>;
      })}
    </section>
    <section className={styles.helpDesk}>
      <h2><Link href={faqEntry}>헬프 데스크</Link></h2>
      <div>
        <Link href={faqEntry} aria-current={pathname === faq ? "page" : undefined}>{supportSections.faq}</Link>
        <Link href={supportContactsHref}>전화번호부</Link>
      </div>
    </section>
  </>;
}
