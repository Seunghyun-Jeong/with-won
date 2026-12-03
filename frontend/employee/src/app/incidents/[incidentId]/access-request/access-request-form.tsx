"use client";

import { useState, type FormEvent } from "react";
import { completedCasesHref } from "../../../case-review-routes";
import { isDemo } from "../../../employee-service";
import styles from "../../../page.module.css";
import { supportHref } from "../../../support-routes";
import { saveReviewValue, useReviewValue } from "../../review-ui/review-session";
import { TextLink } from "../../workspace";
import work from "../../workspace.module.css";
import css from "./access-request.module.css";

const materials = ["사건 상세 정보", "제출 증빙 원본", "사건 처리 이력"] as const;
const completedMaterials = ["AI 심사 보고서", "사건 처리 이력"] as const;
type Request = { scope: string[]; until: string; reason: string };

export function AccessRequestForm({ incidentId, number, completed }: { incidentId: string; number: string; completed: boolean }) {
  const field = completed ? "completed-access-request" : "access-request";
  const stored = useReviewValue(incidentId, field);
  const request: Request | undefined = isDemo && stored ? JSON.parse(stored) : undefined;
  const [error, setError] = useState("");
  const [copy, setCopy] = useState("");
  const [feedback, setFeedback] = useState("");
  const contact = `${supportHref("permissions")}#contact`;

  async function submit(event: FormEvent<HTMLFormElement>) {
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
    if (isDemo) {
      saveReviewValue(incidentId, field, JSON.stringify({ scope, until, reason }));
      return;
    }
    const message = `열람 권한 요청\n사건번호: ${number}\n요청 범위: ${scope.join(", ")}\n열람 종료일: ${until}\n요청 사유: ${reason}`;
    setCopy(message);
    try {
      await navigator.clipboard.writeText(message);
      setFeedback("요청 내용을 복사했습니다. 사내 헬프데스크에 전달해 주세요.");
    } catch {
      setFeedback("아래 요청 내용을 선택해 복사한 뒤 사내 헬프데스크에 전달해 주세요.");
    }
  }

  return (
    <section className={`${work.panel} ${css.panel}`} aria-labelledby="request-heading">
      <h2 id="request-heading">{request ? "시연용 요청 저장 완료" : "열람 요청 내용"}</h2>
      {request ? <>
        <dl className={css.summary}>
          <div><dt>요청 범위</dt><dd>{request.scope.join(" · ")}</dd></div>
          <div><dt>열람 종료일</dt><dd>{request.until}</dd></div>
          <div><dt>요청 사유</dt><dd>{request.reason}</dd></div>
        </dl>
      </> : <form className={css.form} onSubmit={submit} onChange={() => {
        setError("");
        setCopy("");
        setFeedback("");
      }}>
        <fieldset>
          <legend>열람할 자료</legend>
          {(completed ? completedMaterials : materials).map((material) => <label className={css.choice} key={material}>
            <input type="checkbox" name="scope" value={material} />{material}
          </label>)}
        </fieldset>
        <label>열람 종료일<input type="date" name="until" required /></label>
        <label>요청 사유<textarea name="reason" rows={5} required placeholder="자료를 확인해야 하는 업무 사유를 입력해 주세요." /></label>
        <p>고객 식별정보나 증빙 원본은 요청 내용에 포함하지 마세요.</p>
        {error && <p role="alert">{error}</p>}
        <div className={styles.actions}>
          <button type="submit" className={styles.primary}>{isDemo ? "시연 요청 저장" : "요청 내용 복사"}</button>
        </div>
        {!isDemo && <p>작성한 요청은 사내 헬프데스크로 전달해 주세요.</p>}
        {feedback && <p role="status">{feedback}</p>}
        {copy && <textarea aria-label="복사할 요청 내용" value={copy} readOnly rows={6} />}
      </form>}
      <nav className={css.links} aria-label="열람 권한 요청 관련 이동">
        <TextLink href={completed ? completedCasesHref : "/"}>{completed ? "처리 완료 목록" : "전체 사건 목록"}</TextLink>
        <TextLink href={contact}>관리자 문의 안내</TextLink>
      </nav>
    </section>
  );
}
