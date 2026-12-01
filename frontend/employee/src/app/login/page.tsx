import HeaderClock from "../HeaderClock";
import { LoginForm } from "../employee-auth";
import { BankLogo } from "../employee-shell";
import styles from "../page.module.css";

export default function LoginPage() {
  return (
    <main className={styles.login}>
      <header className={styles.loginHeader}>
        <BankLogo login />
        <HeaderClock />
        <span>직원 전용</span>
      </header>
      <div className={styles.loginBody}><LoginForm /></div>
      <footer><span>우리은행</span><span>직원 전용 업무 화면</span></footer>
    </main>
  );
}
