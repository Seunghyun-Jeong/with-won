import Image from "next/image";
import Link from "next/link";
import type { ReactNode } from "react";
import HeaderClock from "./HeaderClock";
import { employeeMenu, expertMenu, prototype } from "./figma-links";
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
          <div className={styles.menu}>
            {employeeMenu.map(([label, href], index) => (
              <Link key={href} href={href} className={index === 0 ? styles.activeNavLink : undefined}>
                <span>{String(index + 1).padStart(2, "0")}</span>{label}
              </Link>
            ))}
          </div>
          <section className={styles.expertMenu}>
            <h2>전문가 시스템</h2>
            {expertMenu.map(([label, id]) => <Link key={id} href={prototype(id)}>{label}</Link>)}
          </section>
          <section className={styles.helpDesk}>
            <h2><Link href={prototype("509:549")}>헬프 데스크</Link></h2>
            <div>
              <Link href={prototype("509:549")}>자주 묻는 질문</Link>
              <Link href={prototype("509:549")}>전화번호부</Link>
            </div>
          </section>
        </nav>
        {children}
      </div>
    </div>
  );
}
