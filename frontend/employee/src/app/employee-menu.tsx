"use client";

import Link from "next/link";
import { usePathname, useSearchParams } from "next/navigation";
import { useCaseNumber } from "./incidents/[incidentId]/workspace/case-number-store";
import { caseSectionHref, caseSections, parseCaseSection } from "./incidents/[incidentId]/workspace/case-sections";
import { dashboardTabHref, dashboardTabs, parseDashboardTab, type DashboardTab } from "./incidents/dashboard/dashboard-tabs";
import styles from "./page.module.css";
import { supportContactsHref, supportHref, supportSections } from "./support-routes";

const expertSections = ["guidelines", "law", "permissions", "sites"] as const;
const incidentPath = /^\/incidents\/(\d+)(\/.*)?$/;

// 사이드바의 사건 목록 메뉴는 대시보드 탭과 같은 목록에서 만든다. 탭이 늘거나 줄어도 두 곳이 어긋나지 않는다.
// 탭 없는 "/"는 전체 사건 탭과 같은 화면이라 별도 "사건 대시보드" 메뉴를 두지 않는다.
const mainMenu = dashboardTabs.map((item) => ({ label: item.label, href: dashboardTabHref(item.key), tab: item.key }));

export function MainMenu() {
  const pathname = usePathname();
  const tab = useSearchParams().get("tab");
  if (incidentPath.test(pathname)) return null;

  // "/"에 tab이 없으면 parseDashboardTab이 "all"을 돌려줘 전체 사건이 선택된다.
  const activeTab: DashboardTab | null = pathname === "/" ? parseDashboardTab(tab) : null;
  return <div className={styles.menu}>
    {mainMenu.map((item, index) => {
      const active = activeTab === item.tab;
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
          {section.label}
        </Link>;
      })}
    </div>
  </div>;
}

export function IncidentMenu() {
  const pathname = usePathname();
  const match = incidentPath.exec(pathname);
  return match ? <CaseMenu incidentId={match[1]} onDetail={!match[2]} /> : null;
}

export function ExpertMenu() {
  const pathname = usePathname();
  return (
    <section className={styles.expertMenu} data-support={pathname.startsWith("/support/") || undefined}>
      <h2>전문가 시스템</h2>
      {expertSections.map((section) => {
        const href = supportHref(section);
        const selected = pathname === href || (section === "permissions" && pathname === supportHref("retention"));
        return <Link key={section} href={href} data-selected={selected || undefined}
          aria-current={pathname === href ? "page" : undefined}>{supportSections[section]}</Link>;
      })}
    </section>
  );
}

export function HelpDesk() {
  const pathname = usePathname();
  const faq = supportHref("faq");
  const faqEntry = pathname === faq || pathname === "/" ? faq : `${faq}?returnTo=${encodeURIComponent(pathname)}`;
  return (
    <section className={styles.helpDesk}>
      <h2><Link href={faqEntry}>헬프 데스크</Link></h2>
      <div>
        <Link href={faqEntry} aria-current={pathname === faq ? "page" : undefined}>{supportSections.faq}</Link>
        <Link href={supportContactsHref}>전화번호부</Link>
      </div>
    </section>
  );
}
