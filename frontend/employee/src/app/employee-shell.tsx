import Image from "next/image";
import Link from "next/link";
import { Suspense, type ReactNode } from "react";
import HeaderClock from "./HeaderClock";
import { ExpertMenu, HelpDesk, IncidentMenu, MainMenu } from "./employee-menu";
import { EmployeeName, LogoutButton } from "./employee-auth";
import styles from "./page.module.css";

export function BankLogo({ login = false }: { login?: boolean }) {
  return (
    <Image
      src="/figma/woori-logo.png"
      alt="우리은행"
      width={login ? 216 : 191}
      height={login ? 52 : 46}
      priority
    />
  );
}

export function EmployeeShell({ children }: { children: ReactNode }) {
  return (
    <div className={styles.shell}>
      <header className={styles.appHeader}>
        <Link href="/" className={styles.brand}>
          <BankLogo />
          <span>직원 시스템</span>
        </Link>
        <div className={styles.accountBar}>
          <HeaderClock />
          <EmployeeName />
          <LogoutButton />
        </div>
      </header>
      <div className={styles.pageBody}>
        <nav className={styles.sidebar} aria-label="주 메뉴">
          {/* 메뉴가 쿼리(tab, section)를 읽어서, 정적 페이지 빌드가 멈추지 않도록 경계를 둔다. */}
          <Suspense><MainMenu /></Suspense>
          <div className={styles.sidebarContent}>
            <Suspense><IncidentMenu /></Suspense>
            <ExpertMenu />
          </div>
          <HelpDesk />
        </nav>
        {children}
      </div>
    </div>
  );
}
