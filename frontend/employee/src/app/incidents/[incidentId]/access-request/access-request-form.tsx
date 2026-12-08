"use client";

import { useState, type FormEvent } from "react";
import { completedCasesHref } from "../../../case-review-routes";
import styles from "../../../page.module.css";
import { TextLink } from "../../workspace";
import work from "../../workspace.module.css";
import css from "./access-request.module.css";

const materials = ["사건 상세 정보", "제출 증빙 원본", "사건 처리 이력"] as const;
const completedMaterials = ["AI 심사 보고서", "사건 처리 이력"] as const;
type Request = { scope: string[]; until: string; reason: string };

export function AccessRequestForm({ number, completed, embedded = false }: {
  number: string; completed: boolean; embedded?: boolean;
}) {
  const [sent, setSent] = useState<Request>();
  const [error, setError] = useState("");

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const scope = data.getAll("scope").map(String);
    const until = String(data.get("until") ?? "");
    const reason = String(data.get("reason") ?? "").trim();
    if (!scope.length || !until || !reason) {
      setError("열람할 자료를 하나 이상 선택하고 요청 사유와 열람 종료일을 입력해 주세요.");
      return;
    }
    setError("");
    setSent({ scope, until, reason });
  }

  return (
    <section className={embedded ? css.embeddedPanel : `${work.panel} ${css.panel}`} aria-label="열람 권한 요청">
      <h2>{sent ? "열람 권한 요청 전송 완료" : "열람 요청 내용"}</h2>
      {sent ? <div role="status" className={css.sent}>
        <p><strong>{number}</strong> 사건의 열람 권한 요청을 전송했습니다.</p>
        <p>시연용 전송이며 실제 관리자에게 전달되거나 저장되지는 않습니다.</p>
        <dl className={css.summary}>
          <div><dt>요청 범위</dt><dd>{sent.scope.join(" · ")}</dd></div>
          <div><dt>열람 종료일</dt><dd>{sent.until}</dd></div>
          <div><dt>요청 사유</dt><dd>{sent.reason}</dd></div>
        </dl>
      </div> : <form className={css.form} onSubmit={submit} onChange={() => setError("")}>
        <fieldset>
          <legend>열람할 자료</legend>
          {(completed ? completedMaterials : materials).map((material, index) => <label className={css.choice} key={material}>
            <input type="checkbox" name="scope" value={material} defaultChecked={index === 0} />{material}
          </label>)}
        </fieldset>
        <label>열람 종료일<input type="date" name="until" required /></label>
        <label>요청 사유<textarea name="reason" rows={5} required placeholder="자료를 확인해야 하는 업무 사유를 입력해 주세요." /></label>
        <p>고객 식별정보나 증빙 원본은 요청 내용에 포함하지 마세요.</p>
        {error && <p role="alert">{error}</p>}
        <div className={styles.actions}>
          <button type="submit" className={styles.primary}>열람 권한 요청 전송</button>
        </div>
      </form>}
      {!embedded && <nav className={css.links} aria-label="열람 권한 요청 관련 이동">
        <TextLink href={completed ? completedCasesHref : "/"}>{completed ? "처리 완료 목록" : "전체 사건 목록"}</TextLink>
      </nav>}
    </section>
  );
}
