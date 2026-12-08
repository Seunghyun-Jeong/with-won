import styles from "../../page.module.css";
import { ActionLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";

export function WorkUnavailable({ title, message, href = "/", back = "사건 목록" }: {
  title: string; message: string; href?: string; back?: string;
}) {
  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title={title} description={message} />
    <ActionLink href={href}>{back}</ActionLink>
  </main>;
}
