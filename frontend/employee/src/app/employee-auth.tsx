"use client";

import { useRef, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { EmployeeApiError, login, logout } from "./employee-service";
import styles from "./page.module.css";
import { supportContactsHref, supportHref } from "./support-routes";

export function LogoutButton() {
  const router = useRouter();
  return <button type="button" onClick={async () => {
    try {
      await logout();
    } catch {
      // The local session is cleared by logout even if the server is unreachable.
    } finally {
      router.replace("/login");
    }
  }}>로그아웃</button>;
}

export function LoginForm() {
  const router = useRouter();
  const passwordInput = useRef<HTMLInputElement>(null);
  const passwordShake = useRef<Animation | undefined>(undefined);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [invalidCredentials, setInvalidCredentials] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    passwordShake.current?.cancel();
    setPending(true);
    setError("");
    setInvalidCredentials(false);
    try {
      await login(String(fields.get("loginId")).trim(), String(fields.get("password")));
      router.replace("/");
    } catch (issue: unknown) {
      if (issue instanceof EmployeeApiError && issue.status === 401) {
        setInvalidCredentials(true);
        if (!window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
          passwordShake.current = passwordInput.current?.animate(
            [0, -6, 6, -4, 4, 0].map((offset) => ({ transform: `translateX(${offset}px)` })),
            { duration: 360, easing: "ease-out" },
          );
        }
      }
      setError(issue instanceof EmployeeApiError && issue.status === 429
        ? "로그인 시도가 많아요. 잠시 후 다시 시도해 주세요."
        : "직원 ID와 비밀번호를 확인해 주세요.");
      setPending(false);
    }
  }

  return (
    <form className={styles.loginCard} onSubmit={submit}>
      <div className={styles.loginIntro}>
        <h1>직원 로그인</h1>
        <p>업무 시스템 이용을 위해 로그인해 주세요.</p>
      </div>
      <label>직원 ID<input name="loginId" autoComplete="username" placeholder="직원 ID를 입력하세요" maxLength={80} required /></label>
      <label>비밀번호<input ref={passwordInput} name="password" type="password" autoComplete="current-password"
        placeholder="비밀번호를 입력하세요" aria-invalid={invalidCredentials || undefined}
        aria-describedby={invalidCredentials ? "login-error" : undefined} required /></label>
      <button type="submit" disabled={pending}>로그인</button>
      {error && <p id="login-error" role="alert">{error}</p>}
      <div className={styles.loginHelp}>
        <a href={`${supportContactsHref}&from=login`}>계정·비밀번호 문의</a>
        <a href={`${supportHref("faq")}?from=login`}>헬프데스크</a>
      </div>
    </form>
  );
}
