"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import type { ReactNode } from "react";
import { analysisHref } from "../../analysis-routes";
import { compensationApplicationHref, type CompensationApplicationScreen } from "../../compensation-application-routes";
import { compensationReviewHref } from "../../compensation-review-routes";
import styles from "../../page.module.css";
import { supplementHref } from "../../supplement-routes";
import { formatWon, useConfirmedTransactions } from "../damage-review-ui/damage-transactions";
import { CaseBanner, InfoCard, TextLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { confirmApplication, staffVersion, submittedApplication, useConfirmedApplication } from "./application-session";
import css from "./compensation-application.module.css";

const primary = `${styles.primary} ${css.primary}`;
const secondary = `${styles.button} ${css.secondary}`;

function Page({ trail, title, description, note, children, actions }: {
  trail: string; title: string; description: string; note?: string; children: ReactNode; actions: ReactNode;
}) {
  return <main className={`${styles.main} ${work.compactPage} ${css.page}`} data-confirm={!!note || undefined}>
    <WorkspaceTitle trail={<span className={css.trail}>{trail}</span>} title={title} description={description} />
    <CaseBanner subtitle="김○○ · 담당 직원 검토" />
    {children}
    {note && <p className={css.note}>{note}</p>}
    <div className={`${styles.actions} ${css.actions}`}>{actions}</div>
  </main>;
}

function Panel({ title, children }: { title: string; children: ReactNode }) {
  return <section className={`${work.panel} ${css.panel}`}><h2>{title}</h2>{children}</section>;
}

export function CompensationApplication({ incidentId, screen }: { incidentId: string; screen: CompensationApplicationScreen }) {
  const router = useRouter();
  const confirmed = useConfirmedApplication(incidentId);
  const transactions = useConfirmedTransactions(incidentId);
  const preliminaryReview = compensationReviewHref(incidentId, "preliminary", transactions?.length);
  const application = submittedApplication;
  const review = compensationApplicationHref(incidentId);
  const versions = compensationApplicationHref(incidentId, "versions");
  const confirmation = compensationApplicationHref(incidentId, "confirm");

  if (screen === "versions") return <Page trail="자율배상 / 제출 이력" title="자율배상 신청서 버전 조회"
    description="최초 제출본, 보완 제출본, 직원 확정본과 변경된 항목을 확인합니다."
    actions={<><Link className={secondary} href={review}>신청서 검토</Link><Link className={primary} href={supplementHref(incidentId, "history")}>재제출 이력</Link></>}>
    <div className={work.columns}>
      <Panel title="제출 및 확정 이력">
        <InfoCard label="v1 · 최초 제출본" description="고객 제출 · 거래 근거 누락" />
        <InfoCard label="v2 · 보완 제출본" description="고객 제출 · 이체확인증 추가" />
        <InfoCard label={confirmed ? `v${confirmed.version} · 직원 확정본` : "직원 확정본"}
          description={confirmed ? `고객 제출본 v${confirmed.source.version} 기준 · ${formatWon(confirmed.source.amount)}` : "확정 이후 표시"} />
      </Panel>
      <Panel title="변경 내용 비교">
        <InfoCard label="신청 금액" description="신청 금액 변경 없음" />
        <InfoCard label="이체확인증" description="미제출 → 보완 제출" />
        <InfoCard label="담당자 검토" description={confirmed ? `신청서와 증빙 대조 결과 · v${confirmed.version} 확정` : "신청서와 증빙 대조 결과 확인"} />
      </Panel>
    </div>
  </Page>;

  if (screen === "confirm") return <Page trail="검토 및 확인" title="자율배상 신청서 확정 확인"
    description={confirmed ? `고객 제출본 v${confirmed.source.version}을 바탕으로 직원 확정본 v${confirmed.version}을 기록했습니다.` : "고객 제출본 v2를 바탕으로 직원 확정본 v3를 기록합니다."}
    note="신청서를 확정하면 담당 직원이 예비심사를 진행합니다."
    actions={<>
      <Link className={secondary} href={review}>돌아가기</Link>
      {confirmed ? <Link className={primary} href={preliminaryReview}>예비심사 열기</Link> :
        <button className={primary} type="button" onClick={() => {
          confirmApplication(incidentId);
          router.push(preliminaryReview);
        }}>확정하고 예비심사 열기</button>}
    </>}>
    <section className={css.confirm} aria-label="확정할 신청서 버전">
      <div><span>직원 확정본</span><strong>v{confirmed?.version ?? staffVersion}</strong></div>
      <strong>기준</strong>
      <p>고객 제출본 v{confirmed?.source.version ?? application.version}</p>
    </section>
  </Page>;

  return <Page trail="자율배상 / 신청서" title="자율배상 신청서 검토·확정"
    description="제출된 신청서와 증빙을 나란히 검토하고 담당 직원이 신청서를 확정합니다."
    actions={<>
      <TextLink href={supplementHref(incidentId)}>보완 요청</TextLink>
      <Link className={primary} href={confirmation}>{confirmed ? "신청서 확정본 확인" : "신청서 확정 확인"}</Link>
    </>}>
    <div className={work.columns}>
      <Panel title="고객 제출 신청서">
        <InfoCard label="제출 버전" description={`보완 제출본 v${application.version} · 최신`} />
        <InfoCard label="신청인" description={application.applicant} />
        <InfoCard label="신청 금액" description={formatWon(application.amount)} />
        <InfoCard label="신청 요지" description={application.purpose} />
        <details className={work.infoCard}>
          <summary>제출 버전 비교</summary>
          <p>v1 최초 제출본 · 거래 근거 누락</p>
          <p>v2 보완 제출본 · 이체확인증 추가</p>
          {confirmed && <p>v{confirmed.version} 직원 확정본 · v{confirmed.source.version} 기준</p>}
          <TextLink href={versions}>전체 버전 이력</TextLink>
        </details>
      </Panel>
      <Panel title="증빙 및 검토 결과">
        <Link className={work.infoCard} href={analysisHref(incidentId, "transfer")}>
          <strong>거래 증빙</strong><p>{application.evidence}</p>
        </Link>
        <InfoCard label="신청인 확인" description="신분증 사본 · 본인 대조 필요" />
        <InfoCard label={confirmed ? "확정 상태" : "확정 시"}
          description={confirmed ? `직원 확정본 v${confirmed.version} 보관 완료` : "직원 확정본을 별도 버전으로 보관합니다."} />
        <InfoCard label="다음 단계" description="신청서 확정 후 별도로 예비심사를 진행합니다." />
      </Panel>
    </div>
  </Page>;
}
