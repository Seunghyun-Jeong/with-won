import styles from "../../page.module.css";
import { WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { DeadlineResults } from "./results";

export default function DeadlinesPage() {
  return (
    <main className={`${styles.main} ${work.compactPage}`}>
      <WorkspaceTitle trail="사건 목록 / 보완 기한" title="보완 기한 · 임박순" description="고객이 아직 답하지 않은 보완 요청의 기한을 기준으로 초과·임박 사건을 먼저 표시합니다." />
      <DeadlineResults />
    </main>
  );
}
