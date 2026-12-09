"use client";

import { useEffect, useRef, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { completedCasesHref } from "../../../case-review-routes";
import { EmployeeApiError, errorState, requestViewGrant, type ViewGrant } from "../../../employee-service";
import styles from "../../../page.module.css";
import { TextLink } from "../../workspace";
import work from "../../workspace.module.css";
import css from "./access-request.module.css";

const materials = ["사건 상세 정보", "제출 증빙(개인정보 가린 사본)", "사건 처리 이력"] as const;
const completedMaterials = ["AI 심사 보고서", "사건 처리 이력"] as const;
// 승인 문구를 읽을 시간. 승인되자마자 이동하면 문구가 보이지 않는다.
const approvedNoticeMs = 1500;
const localDate = (daysFromToday: number) => {
  const date = new Date();
  date.setDate(date.getDate() + daysFromToday);
  return date.toLocaleDateString("sv-SE"); // YYYY-MM-DD(로컬 날짜)
};
type Request = { scope: string[]; until: string; reason: string };

// onApproved는 승인 뒤 사건 상세로 이동한 다음 부르는 곳이다(이미 그 사건 화면에 있으면 이동만으로는 다시 읽지 않아서 필요하다).
export function AccessRequestForm({ incidentId, number, completed, embedded = false, onApproved }: {
  incidentId: string | number; number: string; completed: boolean; embedded?: boolean; onApproved?: () => void;
}) {
  const router = useRouter();
  const [sent, setSent] = useState<{ request: Request; grant: ViewGrant }>();
  const [approved, setApproved] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  // 부모가 다시 그려질 때마다 새 함수를 줘도 기다리는 타이머가 다시 시작하지 않게 ref로 읽는다.
  const approvedCallback = useRef(onApproved);
  useEffect(() => { approvedCallback.current = onApproved; });

  // 서버는 승인 시각을 요청 몇 초 뒤로 정한다. 서버와 화면의 시계가 달라도 되게 승인까지 걸리는 시간(승인 - 요청)만큼 기다린다.
  useEffect(() => {
    if (!sent) return;
    const wait = Math.max(0, Date.parse(sent.grant.approvedAt) - Date.parse(sent.grant.requestedAt));
    let moveTimer: ReturnType<typeof setTimeout> | undefined;
    const approveTimer = setTimeout(() => {
      setApproved(true);
      moveTimer = setTimeout(() => {
        router.push(`/incidents/${encodeURIComponent(String(incidentId))}`);
        approvedCallback.current?.();
      }, approvedNoticeMs);
    }, wait);
    return () => { clearTimeout(approveTimer); clearTimeout(moveTimer); };
  }, [sent, incidentId, router]);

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
    setBusy(true);
    try {
      const grant = await requestViewGrant(String(incidentId), { scope, viewUntil: until, reason });
      setSent({ request: { scope, until, reason }, grant });
    } catch (problem) {
      if (errorState(problem) === "session") router.replace("/incidents/status?state=session");
      else setError(problem instanceof EmployeeApiError && problem.status === 400 && problem.serverMessage
        ? problem.serverMessage : "열람 권한 요청을 보내지 못했습니다. 잠시 뒤 다시 시도해 주세요.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className={embedded ? css.embeddedPanel : `${work.panel} ${css.panel}`} aria-label="열람 권한 요청">
      <h2>{sent ? "열람 권한 요청 전송 완료" : "열람 요청 내용"}</h2>
      {sent ? <div role="status" className={css.sent}>
        <p><strong>{number}</strong> 사건의 열람 권한 요청을 전송했습니다.</p>
        <p>{approved ? "열람 권한이 승인됐습니다. 사건 상세로 이동합니다." : "관리자 승인 대기 중입니다."}</p>
        <dl className={css.summary}>
          <div><dt>요청 범위</dt><dd>{sent.request.scope.join(" · ")}</dd></div>
          <div><dt>열람 종료일</dt><dd>{sent.request.until}</dd></div>
          <div><dt>요청 사유</dt><dd>{sent.request.reason}</dd></div>
        </dl>
      </div> : <form className={css.form} onSubmit={submit} onChange={() => setError("")}>
        <fieldset>
          <legend>열람할 자료</legend>
          {(completed ? completedMaterials : materials).map((material, index) => <label className={css.choice} key={material}>
            <input type="checkbox" name="scope" value={material} defaultChecked={index === 0} />{material}
          </label>)}
        </fieldset>
        <label>열람 종료일<input type="date" name="until" required defaultValue={localDate(7)} min={localDate(0)} /></label>
        <label>요청 사유<textarea name="reason" rows={5} required placeholder="자료를 확인해야 하는 업무 사유를 입력해 주세요." /></label>
        <p>고객 식별정보나 증빙 원본은 요청 내용에 포함하지 마세요.</p>
        {error && <p role="alert">{error}</p>}
        <div className={styles.actions}>
          <button type="submit" className={styles.primary} disabled={busy}>열람 권한 요청 전송</button>
        </div>
      </form>}
      {!embedded && <nav className={css.links} aria-label="열람 권한 요청 관련 이동">
        <TextLink href={completed ? completedCasesHref : "/"}>{completed ? "처리 완료 목록" : "전체 사건 목록"}</TextLink>
      </nav>}
    </section>
  );
}
