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

export function EmployeeMenu() {
  const pathname = usePathname();
  const area = pathname.split("/")[3];
  const active = departmentPages.has(pathname) ? 5 : menuIndexByArea.get(area) ?? 0;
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
