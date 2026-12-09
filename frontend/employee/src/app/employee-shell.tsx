"use client";

import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Suspense, useEffect, useState, type ReactNode } from "react";
import HeaderClock from "./HeaderClock";
import { ExpertMenu, HelpDesk, IncidentMenu, MainMenu } from "./employee-menu";
import { LogoutButton } from "./employee-auth";
import { clearEmployeeSession, employeeAuthorization, EmployeeApiError, employeeRequest, isDemo } from "./employee-service";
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
  const router = useRouter();
  const [employeeName, setEmployeeName] = useState(isDemo ? "김다은" : null);
  const [sessionError, setSessionError] = useState(false);

  useEffect(() => {
    if (isDemo) return;
    if (!employeeAuthorization()) {
      router.replace("/login");
      return;
    }

    const controller = new AbortController();
    employeeRequest<{ role: string; profile: { name: string } }>("auth/session", {
      signal: controller.signal,
      cache: "no-store",
    }).then(({ role, profile }) => {
      if (controller.signal.aborted) return;
      if (role !== "EMPLOYEE") {
        clearEmployeeSession();
        router.replace("/login");
        return;
      }
      setEmployeeName(profile.name);
    }).catch((issue: unknown) => {
      if (controller.signal.aborted) return;
      if (issue instanceof EmployeeApiError && issue.status === 401) return;
      setSessionError(true);
    });
    return () => controller.abort();
  }, [router]);

  if (sessionError) return (
    <main className={styles.main}>
      <p role="alert">로그인 상태를 확인할 수 없습니다.</p>
      <button type="button" onClick={() => window.location.reload()}>다시 시도</button>
    </main>
  );
  if (employeeName === null) return null;

  return (
    <div className={styles.shell}>
      <header className={styles.appHeader}>
        <Link href="/" className={styles.brand}>
          <BankLogo />
          <span>직원 시스템</span>
        </Link>
        <div className={styles.accountBar}>
          <HeaderClock />
          <span>{employeeName ? `${employeeName} 님` : "직원"}</span>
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
