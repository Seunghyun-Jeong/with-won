import Link from "next/link";
import type { ReactNode } from "react";
import { analysisHref } from "../../analysis-routes";
import { caseReviewHref } from "../../case-review-routes";
import { damageReviewHref } from "../../damage-review-routes";
import styles from "../../page.module.css";
import { refundReviewHref } from "../../refund-review-routes";
import { ActionLink, CaseBanner, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import type { RefundDecision } from "./refund-session";
import css from "./refund-review.module.css";

function StatusCard({ title, description, status, href }: { title: string; description: string; status?: string; href?: string }) {
  return <div className={`${work.infoCard} ${css.statusCard}`}>
    <strong>{title}</strong><p>{description}</p>
    {(href || status) && <div className={css.statusActions}>
      {href && <Link className={styles.button} href={href} aria-label={`${title} 원본·관련 화면`}>원본·관련 화면</Link>}
      {status && <b>{status}</b>}
    </div>}
  </div>;
}

function WidePage({ title, trail, description, state, leftTitle, rightTitle, left, right, note, actions }: {
  title: string; trail: string; description: string; state: string; leftTitle: string; rightTitle: string;
  left: ReactNode; right: ReactNode; note: string; actions: ReactNode;
}) {
  return <main className={`${styles.main} ${css.wide}`}>
    <WorkspaceTitle trail={<span className={css.trail}>{trail}</span>} title={title} description={description} />
    <CaseBanner subtitle="금융소비자보호센터 · 시연용 사건" state={state} />
    <div className={`${work.columns} ${work.workflowColumns} ${css.wideColumns}`}>
      <section className={work.panel}><h2>{leftTitle}</h2>{left}</section>
      <section className={work.panel}><h2>{rightTitle}</h2>{right}</section>
    </div>
    <footer className={`${work.panel} ${work.workflowFooter} ${css.wideFooter}`}><p>{note}</p><div className={styles.actions}>{actions}</div></footer>
  </main>;
}

export function SubmittedRefund({ incidentId, decision, evidence }: { incidentId: string; decision?: RefundDecision; evidence: string }) {
  return <WidePage title="금감원 제출 완료" trail="환급 / 제출 결과"
    description="환급 절차의 제출이 완료됐습니다. 남은 절차와 고객 통지 상태를 확인하세요."
    state="진행 중" leftTitle="신청 절차별 상태" rightTitle="금감원 제출 기록"
    left={<>
      <StatusCard title="피해금 환급" description={decision ? "선택한 심사 근거를 제출했습니다." : "피해구제 신청서 v2와 확정 거래 근거를 제출했습니다."} status="제출 완료"
        href={analysisHref(incidentId, decision && !decision.evidence.includes("application") ? "transfer" : "pdf")} />
      <StatusCard title="자율배상" description="자율배상은 별도 절차로 진행합니다." status="결정 전" />
      <StatusCard title="사건 상태" description="신청 절차 중 자율배상 심사가 남아 있습니다." status="진행 중" />
      <StatusCard title="고객 통지" description="환급 제출 결과의 고객 통지 상태를 확인합니다." status="발송 대기" />
    </>}
    right={<>
      <StatusCard title="제출 근거" description={decision ? evidence : "피해구제 신청서 v2 및 확정 피해 거래 대조 내역"} />
      <StatusCard title="종결 조건" description="신청한 절차가 모두 종료되면 사건 종결 상태를 표시합니다." />
      {decision && <StatusCard title="판단 사유" description={decision.reason} />}
    </>}
    note="환급 제출 이후 자율배상 심사를 계속할 수 있습니다."
    actions={<><ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>
      <ActionLink href={caseReviewHref(incidentId)}>통지·사건 상태 확인</ActionLink>
      <ActionLink href={damageReviewHref(incidentId)}>자율배상 심사</ActionLink></>} />;
}

export function RefundObjection({ incidentId }: { incidentId: string }) {
  return <WidePage title="계좌 명의인 이의제기 접수·검토" trail="법정 환급 · 이의제기"
    description="정상 거래라는 주장과 객관적 소명자료를 대조하고, 통지와 조치 범위를 기록합니다."
    state="이의제기 없음" leftTitle="이의제기 대상과 소명" rightTitle="접수·통지·정지 판단"
    left={<>
      <StatusCard title="이의 대상 거래" description="계좌 A · TR-002 · 주장: 정상 판매대금" status="이의제기 없음" href={analysisHref(incidentId, "chat")} />
      <StatusCard title="신청서와 소명자료" description="법정 신청서·명의인 신분증·계약·대금 영수증 예시" status="소명 확인 전" href={analysisHref(incidentId, "pdf")} />
      <StatusCard title="피해자 통지" description="접수 요건에 해당하는 경우 피해자에 즉시 통지" status="통지 전" />
      <StatusCard title="금감원 통지" description="접수 요건에 해당하는 경우 금융감독원에 즉시 통지" status="통지 전" />
    </>}
    right={<>
      <StatusCard title="기한 확인" description="지급정지일 이후 최초 공고일 기준 2개월이 경과하기 전까지의 신청 여부를 확인합니다." />
      <StatusCard title="조치 근거" description="명의인 주장만으로 해제되지 않습니다. 소명 범위와 유지·일부 종료·종료 사유를 기록합니다." />
    </>}
    note="상태와 금액은 시연용 예시입니다."
    actions={<><ActionLink href={refundReviewHref(incidentId, "submitted")}>공고·회신</ActionLink>
      <ActionLink href={analysisHref(incidentId, "discrepancy")}>원본 증빙 비교</ActionLink>
      <ActionLink href={caseReviewHref(incidentId, "history")} primary>사건 처리 이력</ActionLink></>} />;
}
