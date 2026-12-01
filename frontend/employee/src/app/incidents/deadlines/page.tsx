import styles from "../../page.module.css";
import { WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { DeadlineResults } from "./results";

export default function DeadlinesPage() {
  return (
    <main className={`${styles.main} ${work.compactPage}`}>
      <WorkspaceTitle trail="사건 목록 / 제출 기한" title="환급 제출 기한 · 임박순" description="현재 적용 중인 기한을 기준으로 초과·임박 사건을 먼저 표시합니다." />
      <DeadlineResults />
    </main>
  );
}
