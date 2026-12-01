"use client";

import { useState, type FormEvent } from "react";
import Link from "next/link";
import styles from "./page.module.css";

type CaseItem = {
  incidentId: string;
  caseNumber: string;
  caseType: string;
  receivedDate: string;
  dueDate: string;
  amount: number;
  aiStatus: string;
  assignee: string;
  actionLabel: string;
};

type SearchFormProps = {
  selectedType: string;
  selectedStatus: string;
  onTypeChange: (value: string) => void;
  onStatusChange: (value: string) => void;
  onSearch: (event: FormEvent<HTMLFormElement>) => void;
  onReset: () => void;
};

const CASES: CaseItem[] = [];

const CASE_TYPE_OPTIONS = ["사건 유형 전체", "기관 사칭", "대출 빙자"];
const CASE_STATUS_OPTIONS = ["상태 전체", "접수", "검토중", "종결"];

const SUMMARY_ITEMS = [
  { label: "부서 접수", value: "-" },
  { label: "담당 사건", value: "-" },
  { label: "미배정 사건", value: "-" },
  { label: "처리 완료", value: "-" },
];

export default function Home() {
  const [selectedType, setSelectedType] = useState(CASE_TYPE_OPTIONS[0]);
  const [selectedStatus, setSelectedStatus] = useState(CASE_STATUS_OPTIONS[0]);

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    const formData = new FormData(event.currentTarget);
    const startDate = formData.get("startDate");
    const endDate = formData.get("endDate");

    if (
      typeof startDate === "string" &&
      typeof endDate === "string" &&
      startDate > endDate
    ) {
      alert("시작일은 종료일보다 늦을 수 없습니다.");
    }
  }

  function handleReset() {
    setSelectedType(CASE_TYPE_OPTIONS[0]);
    setSelectedStatus(CASE_STATUS_OPTIONS[0]);
  }

  return (
    <div className={styles.page}>
      <header>
        <span>우리은행 직원 시스템</span>
        <button type="button">로그아웃</button>
      </header>

      <div className={styles.pageBody}>
        <nav aria-label="주 메뉴">
          <Link href="/" className={styles.activeNavLink}>
            사건 목록
          </Link>
        </nav>

        <main className={styles.main}>
          <div className={styles.intro}>
            <h1>전체 사건 조회</h1>
          </div>

          <SummaryCards />

          <SearchForm
            selectedType={selectedType}
            selectedStatus={selectedStatus}
            onTypeChange={setSelectedType}
            onStatusChange={setSelectedStatus}
            onSearch={handleSearch}
            onReset={handleReset}
          />

          <CaseListPanel cases={CASES} selectedType={selectedType} />
        </main>
      </div>
    </div>
  );
}

function SummaryCards() {
  return (
    <section className={styles.summaryCards} aria-label="사건 요약">
      {SUMMARY_ITEMS.map(({ label, value }) => (
        <div key={label}>
          <p>{label}</p>
          <p>{value}</p>
        </div>
      ))}
    </section>
  );
}

function SearchForm({
  selectedType,
  selectedStatus,
  onTypeChange,
  onStatusChange,
  onSearch,
  onReset,
}: SearchFormProps) {
  return (
    <form className={styles.searchBar} onSubmit={onSearch} onReset={onReset}>
      <input
        type="search"
        name="keyword"
        placeholder="사건번호 / 신청자(마스킹) 검색"
      />

      <select
        value={selectedType}
        onChange={(event) => onTypeChange(event.target.value)}
      >
        {CASE_TYPE_OPTIONS.map((type) => (
          <option key={type}>{type}</option>
        ))}
      </select>

      <select
        name="status"
        value={selectedStatus}
        onChange={(event) => onStatusChange(event.target.value)}
      >
        {CASE_STATUS_OPTIONS.map((status) => (
          <option key={status}>{status}</option>
        ))}
      </select>

      <details>
        <summary>접수일: 전체 기간</summary>
        <label>
          시작일:
          <input type="date" name="startDate" />
        </label>
        <label>
          종료일:
          <input type="date" name="endDate" />
        </label>
      </details>

      <button type="submit" className={styles.searchButton}>
        검색
      </button>
      <button type="reset">초기화</button>
    </form>
  );
}

function CaseListPanel({
  cases,
  selectedType,
}: {
  cases: CaseItem[];
  selectedType: string;
}) {
  const visibleCases = cases.filter(
    (item) =>
      selectedType === CASE_TYPE_OPTIONS[0] || selectedType === item.caseType,
  );

  return (
    <section className={styles.caseListPanel} aria-labelledby="case-list-title">
      <div className={styles.caseTabs}>
        <button type="button">전체사건</button>
        <button type="button">담당사건</button>
        <button type="button">미배정 사건</button>
        <button type="button">처리 완료</button>
      </div>

      <div className={styles.caseListHeader}>
        <h2 id="case-list-title">전체 사건</h2>
        <select aria-label="사건 정렬">
          <option>최신순</option>
          <option>마감일순</option>
        </select>
      </div>

      <p>미배정 사건은 담당자로 배정된 후 원본을 열람할 수 있습니다.</p>

      <table>
        <thead>
          <tr>
            <th>사건번호</th>
            <th>사건 유형</th>
            <th>접수일</th>
            <th>마감일</th>
            <th>피해금액</th>
            <th>AI 분석 상태</th>
            <th>담당자</th>
            <th>조치</th>
          </tr>
        </thead>
        <tbody>
          {visibleCases.length > 0 ? (
            visibleCases.map((item) => (
              <tr key={item.incidentId}>
                <td>{item.caseNumber}</td>
                <td>{item.caseType}</td>
                <td>{item.receivedDate}</td>
                <td>{item.dueDate}</td>
                <td>{item.amount}</td>
                <td>{item.aiStatus}</td>
                <td>{item.assignee}</td>
                <td>
                  <button type="button">{item.actionLabel}</button>
                </td>
              </tr>
            ))
          ) : (
            <tr>
              <td colSpan={8}>표시할 사건이 없습니다.</td>
            </tr>
          )}
        </tbody>
      </table>
    </section>
  );
}
