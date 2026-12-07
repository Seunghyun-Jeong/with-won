"use client";

import Link from "next/link";
import { usePathname, useSearchParams } from "next/navigation";
import { useCaseNumber } from "./incidents/[incidentId]/workspace/case-number-store";
import { caseSectionHref, caseSections, parseCaseSection } from "./incidents/[incidentId]/workspace/case-sections";
import { dashboardTabHref, parseDashboardTab } from "./incidents/dashboard/dashboard-tabs";
import styles from "./page.module.css";
import { supportContactsHref, supportHref, supportSections } from "./support-routes";

const expertSections = ["guidelines", "law", "permissions", "sites"] as const;

const mainMenu = [
  { label: "사건 대시보드", href: "/", tab: undefined },
  { label: "전체 사건", href: dashboardTabHref("all"), tab: "all" },
  { label: "내 담당 사건", href: dashboardTabHref("mine"), tab: "mine" },
  { label: "보완 대기 사건", href: dashboardTabHref("waiting"), tab: "waiting" },
] as const;

function MainMenu() {
  const pathname = usePathname();
  const tab = useSearchParams().get("tab");
  const activeTab = pathname === "/" ? (tab ? parseDashboardTab(tab) : undefined) : null;
  return <div className={styles.menu}>
    {mainMenu.map((item, index) => {
      const active = activeTab !== null && activeTab === item.tab;
      return <Link key={item.href} href={item.href} className={active ? styles.activeNavLink : undefined} aria-current={active ? "page" : undefined}>
        <span>{String(index + 1).padStart(2, "0")}</span>{item.label}
      </Link>;
    })}
  </div>;
}

function CaseMenu({ incidentId, onDetail }: { incidentId: string; onDetail: boolean }) {
  const active = parseCaseSection(useSearchParams().get("section"));
  const number = useCaseNumber(incidentId);
  return <div className={styles.caseMenu}>
    <Link href="/" className={styles.caseBack}>← 사건 목록으로</Link>
    <h2>사건 내부 메뉴</h2>
    <p>{number ?? " "}</p>
    <div className={styles.caseMenuItems}>
      {caseSections.map((section) => {
        const current = onDetail && section.key === active;
        return <Link key={section.key} href={caseSectionHref(incidentId, section.key)}
          className={current ? styles.caseMenuActive : undefined} aria-current={current ? "page" : undefined}>
          <span>{section.label}</span>{section.core && <span className={styles.caseStar} aria-label="핵심 화면">★</span>}
        </Link>;
      })}
    </div>
  </div>;
}

export function EmployeeMenu() {
  const pathname = usePathname();
  const match = /^\/incidents\/(\d+)(\/.*)?$/.exec(pathname);
  if (match) return <CaseMenu incidentId={match[1]} onDetail={!match[2]} />;
  return <MainMenu />;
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
