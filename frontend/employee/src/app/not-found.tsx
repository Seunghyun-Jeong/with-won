import Link from "next/link";
import { WibiRunner } from "./wibi-runner";
import styles from "./not-found.module.css";

export default function NotFound() {
  return (
    <main className={styles.page}>
      <div className={styles.content}>
        <p className={styles.brand}>With-Won</p>
        <WibiRunner />
        <div className={styles.message}>
          <h1>페이지를 찾을 수 없어요</h1>
          <p>주소를 확인하거나 로그인 화면으로 돌아가 주세요.</p>
          <Link className={styles.login} href="/login">로그인 화면으로</Link>
        </div>
      </div>
    </main>
  );
}
