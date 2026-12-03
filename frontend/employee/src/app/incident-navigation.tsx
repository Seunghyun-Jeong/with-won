import Link from "next/link";
import { useId, type ReactNode } from "react";
import { completedCasesHref } from "./case-review-routes";
import styles from "./page.module.css";

const incidentPages = [
  { view: "all", href: "/", label: "전체 사건", summaryLabel: "부서 접수" },
  { view: "mine", href: "/incidents/mine", label: "담당 사건" },
  { view: "unassigned", href: "/incidents/unassigned", label: "미배정 사건" },
  { view: "completed", href: completedCasesHref, label: "처리 완료" },
] as const;

type IncidentPageView = (typeof incidentPages)[number]["view"];

export function IncidentSummaryCards({ view, counts }: {
  view: IncidentPageView;
  counts: Record<IncidentPageView, number | undefined>;
}) {
  return (
    <nav className={styles.summaryCards} aria-label="사건 요약">
      {incidentPages.map((page) => {
        const count = counts[page.view];
        return (
          <Link key={page.view} href={page.href} className={styles.summaryCard}
            aria-current={page.view === view ? "page" : undefined}>
            <p>{"summaryLabel" in page ? page.summaryLabel : page.label}</p>
            <strong>{count === undefined ? "—" : `${count}건`}</strong>
          </Link>
        );
      })}
    </nav>
  );
}

function IncidentTabs({ view }: { view: IncidentPageView }) {
  return (
    <nav className={styles.caseTabs} aria-label="사건 목록">
      {incidentPages.map((page) => (
        <Link key={page.view} href={page.href} aria-current={page.view === view ? "page" : undefined}>
          {page.label}
        </Link>
      ))}
    </nav>
  );
}

export function IncidentListPanel({ view, sort, onSortChange, statusColumns, emptyMessage, children }: {
  view: IncidentPageView;
  sort: string;
  onSortChange: (sort: string) => void;
  statusColumns: string[];
  emptyMessage?: string;
  children: ReactNode;
}) {
  const titleId = useId();
  const title = incidentPages.find((page) => page.view === view)?.label;
  const headings = ["사건번호", "사건 유형", "접수일", "마감일", "피해금액", ...statusColumns, "조치"];

  return (
    <div>
      <IncidentTabs view={view} />
      <section className={styles.casePanel} aria-labelledby={titleId}>
        <header className={styles.caseListHeader}>
          <div>
            <h2 id={titleId}>{title}</h2>
            <p>내부 권한에 따라 비공개 항목은 마스킹됩니다.</p>
          </div>
          <label className={styles.sortControl}>
            <select aria-label="사건 정렬" value={sort} onChange={(event) => onSortChange(event.target.value)}>
              <option value="recent">최근 접수순</option>
              <option value="deadline">마감일 순</option>
            </select>
            <span aria-hidden="true">▾</span>
          </label>
        </header>
        <div className={styles.tableFrame} role="region" aria-label={`${title} 목록`} tabIndex={0}>
          <table className={styles.incidentTable}>
            <colgroup>{headings.map((heading) => <col key={heading} />)}</colgroup>
            <thead><tr>{headings.map((heading) => <th scope="col" key={heading}>{heading}</th>)}</tr></thead>
            <tbody>
              {emptyMessage ? <tr><td className={styles.emptyIncidents} colSpan={headings.length}>{emptyMessage}</td></tr> : children}
            </tbody>
          </table>
        </div>
        <p className={styles.privacyNotice}>※ 「개인정보 보호법」 제18조 및 제59조에 따라 고객정보의 목적 외 이용, 무단 제공 및 누설을 금합니다.</p>
      </section>
    </div>
  );
}
