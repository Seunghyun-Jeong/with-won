"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type ReactNode } from "react";
import { compensationReviewHref } from "../../compensation-review-routes";
import { damageReviewHref, type DamageReviewScreen } from "../../damage-review-routes";
import styles from "../../page.module.css";
import { saveReviewValue, useReviewDraft, useReviewValue } from "../review-ui/review-session";
import { useCompensationReview } from "../compensation-review-ui/review-state";
import { CaseBanner, InfoCard, MoreActions, TextLink, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";
import { DamageOverview } from "./damage-overview";
import {
  confirmedTransactionsField, damageTotal, damageTransactions, formatWon, oneTransaction, parseTransactions,
  serializeTransactions, transactionSelectionHref, twoTransactions, useConfirmedTransactions, type DamageTransaction,
} from "./damage-transactions";
import { demoRefundResults, useRefundResults } from "./refund-results";
import css from "./damage-review.module.css";

const transactionTrail = "환급·자율배상 / 피해 거래";
const primary = `${styles.primary} ${css.primaryAction}`;

function CompactPage({ trail = transactionTrail, title, description, children, actions, note }: {
  trail?: string; title: string; description: string; children: ReactNode; actions: ReactNode; note?: string;
}) {
  return <main className={`${styles.main} ${work.compactPage} ${css.compact}`} data-confirm={!!note || undefined}>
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

function selectionScreen(count: number) {
  return count === 1 ? "select-one" : "select";
}

function TransactionSelection({ incidentId, initial }: { incidentId: string; initial: DamageTransaction[] }) {
  const [selected, setSelected] = useState(initial);
  const one = selected.length === 1;
  const second = damageTransactions[1];
  const hasSecond = selected.includes(second);
  const [draft, setDraft] = useReviewDraft(incidentId, "damage-review.selection-notes");
  const notes: Record<string, string> = draft ? JSON.parse(draft) : {};

  function toggle(transaction: DamageTransaction, checked: boolean) {
    setSelected((previous) => checked
      ? damageTransactions.filter((item) => item === transaction || previous.includes(item))
      : previous.filter((item) => item !== transaction));
  }

  const confirmHref = transactionSelectionHref(incidentId, one ? "confirm-one" : "confirm", selected);
  const shortcut = hasSecond ? selected.filter((item) => item !== second) : [...selected, second];
  const shortcutLink = (label: string) => <Link className={`${styles.soft} ${css.shortcut}`}
    href={transactionSelectionHref(incidentId, selectionScreen(shortcut.length), shortcut)}>{label}</Link>;

  return <CompactPage title={one ? "피해 거래 직접 선택 · 1건" : "피해 거래 직접 선택 및 확정"}
    description={one ? "선택을 해제한 거래를 확정 금액에서 제외했습니다." : "자동 대조 후보가 없으면 고객의 모의 거래 목록에서 피해 거래를 직접 선택합니다."}
    actions={<>
      <TextLink href={damageReviewHref(incidentId)}>심사 종합</TextLink>
      {(hasSecond || one) && <MoreActions label="선택 옵션">{shortcutLink(hasSecond ? "TR-002 선택 해제" : "TR-002 다시 선택")}</MoreActions>}
      {selected.length ? <Link className={primary} href={confirmHref}>{one ? "1건 확정 확인" : "피해 거래 확정 확인"}</Link> :
        <button className={primary} type="button" disabled>피해 거래 확정 확인</button>}
    </>}>
    <div className={work.columns}>
      <Panel title="모의 거래 목록">
        {damageTransactions.map((transaction) => {
          const checked = selected.includes(transaction);
          const caption = one ? checked ? "피해 거래" : transaction === second ? "선택 해제" : "미선택" : `11.23 ${transaction.time}`;
          return <section className={css.transactionRecord} key={transaction.id}><label className={`${work.infoCard} ${css.transactionOption}`}>
            <span><input type="checkbox" aria-label={transaction.id} checked={checked}
              onChange={(event) => toggle(transaction, event.target.checked)} /><strong>{transaction.id} · {caption}</strong></span>
            <span>수취 계좌 ••{transaction.account} · {formatWon(transaction.amount)} · 환급 {transaction.refund === null ? "미등록" : formatWon(transaction.refund)}</span>
          </label>
          <details><summary>선택·제외 사유{notes[transaction.id] ? " · 작성됨" : ""}</summary>
            <textarea aria-label={`${transaction.id} 선택·제외 사유`} rows={3} value={notes[transaction.id] ?? ""}
              onChange={(event) => setDraft(JSON.stringify({ ...notes, [transaction.id]: event.target.value }))} />
          </details></section>;
        })}
      </Panel>
      <Panel title="선택 결과">
        <div className={css.selectionSummary} aria-live="polite">
          <InfoCard label="선택 거래" description={`${selected.length}건`} />
          <InfoCard label="확정 피해액 합계" description={formatWon(damageTotal(selected))} />
          {!one && <InfoCard label="확정 전 확인" description="거래별 피해 여부, 수취 계좌, 환급 상태를 확인합니다." />}
        </div>
      </Panel>
    </div>
  </CompactPage>;
}

export function DamageReview({ incidentId, screen, selection }: { incidentId: string; screen: DamageReviewScreen; selection?: string }) {
  const router = useRouter();
  const confirmed = useConfirmedTransactions(incidentId);
  const savedRefundResults = useRefundResults(incidentId);
  const overview = damageReviewHref(incidentId);
  const picked = selection === undefined
    ? screen === "select" || screen === "confirm" ? twoTransactions : oneTransaction
    : parseTransactions(selection);
  const finalized = confirmed ?? picked;
  const compensation = useCompensationReview(incidentId, finalized);
  const refundResults = demoRefundResults(finalized, savedRefundResults);
  const draftNotes = useReviewValue(incidentId, "damage-review.selection-notes");
  const savedNotes = useReviewValue(incidentId, "damage-review.confirmed-notes");
  const confirmedNotes = Object.entries<string>(savedNotes ? JSON.parse(savedNotes) : {}).filter(([, note]) => note.trim());

  function confirm() {
    if (!picked.length) return;
    saveReviewValue(incidentId, confirmedTransactionsField, serializeTransactions(picked));
    saveReviewValue(incidentId, "damage-review.confirmed-notes", draftNotes);
    router.push(picked.length === 1 ? damageReviewHref(incidentId, "confirmed") : overview);
  }

  if (screen === "overview") return <DamageOverview incidentId={incidentId} confirmed={confirmed} refunds={savedRefundResults} />;
  if (screen === "select" || screen === "select-one") return <TransactionSelection incidentId={incidentId} initial={picked} />;

  if (screen === "confirm" || screen === "confirm-one") {
    const back = transactionSelectionHref(incidentId, selectionScreen(picked.length), picked);
    const total = formatWon(damageTotal(picked));
    if (picked.length === 1) return <CompactPage title="피해 거래 1건 확정 확인" description="선택한 거래와 금액을 확인합니다."
      actions={<>
        <Link className={`${styles.button} ${css.backAction}`} href={back}>거래 선택 돌아가기</Link>
        <button className={primary} type="button" onClick={confirm}>피해 거래 확정</button>
      </>}>
      <div className={work.columns}>
        <Panel title="확정 대상">
          <InfoCard label="거래" description={`${picked[0].id} · 수취 계좌 ••${picked[0].account}`} />
          <InfoCard label="확정 피해액 합계" description={total} />
        </Panel>
        <Panel title="절차 반영"><InfoCard label="확정 후" description="선택한 1건을 절차별 심사에서 확인합니다." /></Panel>
      </div>
    </CompactPage>;

    return <CompactPage trail="검토 및 확인" title="피해 거래 확정 확인"
      description={picked.length ? `선택한 피해 거래 ${picked.length}건을 확정합니다.` : "확정할 피해 거래를 선택해 주세요."}
      note="확정 거래는 절차별 심사에서 확인할 수 있습니다."
      actions={<>
        <Link className={`${styles.button} ${css.backAction}`} href={back}>돌아가기</Link>
        <button className={primary} type="button" onClick={confirm} disabled={!picked.length}>{picked.length}건 · {total} 확정</button>
      </>}>
      <section className={css.confirmTotal}><span>확정 합계 · {picked.length}건</span><strong>{total}</strong></section>
    </CompactPage>;
  }

  const total = formatWon(damageTotal(finalized));
  if (screen === "confirmed") return <CompactPage title={`피해 거래 ${finalized.length}건 확정 완료`}
    description={`거래 ${finalized.map(({ id }) => id).join("·")}을 피해 거래로 확정했습니다.`}
    actions={<Link className={primary} href={damageReviewHref(incidentId, "review")}>환급·자율배상 심사</Link>}>
    <div className={work.columns}>
      <Panel title="확정 결과">
        <InfoCard label="선택 건수" description={`${finalized.length}건`} />
        <InfoCard label="수취 계좌" description={finalized.map(({ account }) => `••${account}`).join(" · ")} />
        <InfoCard label="피해액 합계" description={total} />
        {confirmedNotes.map(([id, note]) => <InfoCard key={id} label={`${id} · 선택·제외 사유`} description={note} />)}
      </Panel>
      <Panel title="다음 업무"><InfoCard label="환급·자율배상 심사" description="확정한 거래를 바탕으로 심사를 진행합니다." /></Panel>
    </div>
  </CompactPage>;

  return <CompactPage trail="환급·자율배상 / 심사" title={`환급·자율배상 심사 · 피해 거래 ${finalized.length}건`}
    description="확정 거래와 예비심사 및 계좌별 환급 결과를 확인합니다."
    actions={<>
      <Link className={`${styles.button} ${css.backAction}`} href={transactionSelectionHref(incidentId, selectionScreen(finalized.length), finalized)}>거래 선택 변경</Link>
      <Link className={primary} href={compensationReviewHref(incidentId, "preliminary", finalized.length)}>자율배상 예비심사</Link>
    </>}>
    <div className={work.columns}>
      <Panel title="확정 피해 거래">
        {finalized.map(({ id, account, amount }) => <InfoCard key={id} label={`${id} · 수취 계좌 ••${account}`} description={`피해액 ${formatWon(amount)}`} />)}
        <InfoCard label="확정 피해액 합계" description={`${finalized.length}건 · ${total}`} />
        {confirmedNotes.map(([id, note]) => <InfoCard key={id} label={`${id} · 선택·제외 사유`} description={note} />)}
      </Panel>
      <Panel title="배상액 계산 및 승인 조건">
        <InfoCard label="예비심사" description={compensation.preliminary?.complete ? "확정 완료" : "확정 필요"} />
        {finalized.map(({ account }) => <InfoCard key={account} label={`계좌 ••${account}`}
          description={refundResults[account] ? "환급 결과 등록" : "환급 결과 미등록"} />)}
        <InfoCard label="계산 및 승인" description={compensation.preliminary?.complete && finalized.every(({ account }) => refundResults[account])
          ? "예비심사와 계좌별 환급 결과 확정 완료" : "대기 · 예비심사와 필수 환급 결과를 모두 확정해 주세요."} />
      </Panel>
    </div>
  </CompactPage>;
}
