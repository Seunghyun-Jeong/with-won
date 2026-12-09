"use client";

import { useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import { employeeAuthorization } from "../employee-service";
import styles from "../page.module.css";
import { supportSections } from "../support-routes";
import { legalPageSize, splitLawQuery, type LegalDetail, type LegalKind, type LegalResult, type LegalSearch } from "./legal-reference-types";
import { Icon, Panel, SupportLink, SupportPage } from "./support-ui";
import css from "./support.module.css";
import lawCss from "./law-reference.module.css";

type Filter = "all" | LegalKind;
const filters: { value: Filter; label: string }[] = [
  { value: "all", label: "전체" }, { value: "law", label: "현행법령" }, { value: "case", label: "판례" },
];
const labels = { law: "현행법령", case: "판례" };
const messages: Record<string, string> = {
  invalid: "검색어나 조회 조건을 확인해 주세요.",
  login: "직원 계정으로 로그인한 후 법령·판례를 조회해 주세요.",
  unconfigured: "법령정보 API 인증 설정이 필요합니다.",
  provider_access: "법제처 API에서 접속 정보를 확인할 수 없습니다. 서버의 IP와 도메인 등록을 확인해 주세요.",
  unavailable: "국가법령정보센터에서 자료를 가져오지 못했습니다. 잠시 후 다시 시도해 주세요.",
};

// 검색어 강조: 법령명·키워드에서 두 글자 이상 단어만 (조문 번호 "제N조"는 제외)
function searchTerms(query: string) {
  const words = splitLawQuery(query).name.split(/\s+/).filter((word) => word.length >= 2);
  return Array.from(new Set(words)).slice(0, 5);
}

function Highlight({ text, terms }: { text: string; terms: string[] }) {
  if (!terms.length) return <>{text}</>;
  const pattern = new RegExp("(" + terms.map((term) => term.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")).join("|") + ")", "g");
  const parts: ReactNode[] = text.split(pattern).map((part, index) =>
    index % 2 === 1 ? <mark key={index} className={lawCss.mark}>{part}</mark> : part);
  return <>{parts}</>;
}

// 본문 문단 나누기: 빈 줄, 그리고 판례의 [1] [2] 번호 앞에서 끊는다
function textBlocks(text: string) {
  return text.split(/\n\s*\n|\n(?=\s*\[\d+\])/).map((block) => block.trim()).filter(Boolean);
}

async function lookup<T>(parameters: URLSearchParams, signal: AbortSignal): Promise<T> {
  const headers = new Headers();
  const authorization = employeeAuthorization();
  if (authorization) headers.set("Authorization", authorization);
  const response = await fetch("/support/legal-reference?" + parameters, { headers, signal })
    .catch(() => { throw new Error(messages.unavailable); });
  const data = await response.json().catch(() => null);
  if (!response.ok) {
    const code = typeof data?.error === "string" ? data.error : response.status === 401 ? "login" : "unavailable";
    throw new Error(Object.hasOwn(messages, code) ? messages[code] : messages.unavailable);
  }
  const valid = parameters.has("id")
    ? typeof data?.title === "string" && Array.isArray(data.sections)
    : typeof data?.total === "number" && Array.isArray(data.results);
  if (!valid) throw new Error(messages.unavailable);
  return data;
}

export function LawReference() {
  const [input, setInput] = useState("지급정지");
  const [filter, setFilter] = useState<Filter>("all");
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(1);
  const [results, setResults] = useState<LegalResult[]>([]);
  const [total, setTotal] = useState(0);
  const [lastPage, setLastPage] = useState(1);
  const [searching, setSearching] = useState(false);
  const [searchErrors, setSearchErrors] = useState<string[]>([]);
  const [selected, setSelected] = useState<LegalResult>();
  const [detail, setDetail] = useState<LegalDetail>();
  const [sectionId, setSectionId] = useState("");
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [detailError, setDetailError] = useState("");
  const searchRequest = useRef<AbortController | null>(null);
  const detailRequest = useRef<AbortController | null>(null);

  useEffect(() => () => {
    searchRequest.current?.abort();
    detailRequest.current?.abort();
  }, []);

  async function selectResult(result: LegalResult, searched: string) {
    detailRequest.current?.abort();
    const controller = new AbortController();
    detailRequest.current = controller;
    setSelected(result);
    setDetail(undefined);
    setDetailError("");
    setLoadingDetail(true);
    const params = new URLSearchParams({ kind: result.kind, id: result.id });
    if (result.effectiveDate) params.set("effectiveDate", result.effectiveDate);
    try {
      const document = await lookup<LegalDetail>(params, controller.signal);
      if (controller.signal.aborted) return;
      const requested = result.kind === "law" ? splitLawQuery(searched).article : undefined;
      const section = requested && document.sections.some(({ id }) => id === requested)
        ? requested
        : document.sections[0]?.id ?? "";
      setSectionId(section);
      setDetail(document);
      if (requested && requested !== section) setDetailError("이 법령에서 입력한 조문 번호를 찾을 수 없습니다.");
    } catch (error) {
      if (!controller.signal.aborted) setDetailError(error instanceof Error ? error.message : messages.unavailable);
    } finally {
      if (!controller.signal.aborted) setLoadingDetail(false);
    }
  }

  async function runSearch(nextQuery: string, nextFilter: Filter, nextPage: number) {
    searchRequest.current?.abort();
    detailRequest.current?.abort();
    const controller = new AbortController();
    searchRequest.current = controller;
    setQuery(nextQuery);
    setPage(nextPage);
    setSearchErrors([]);
    setSearching(true);
    setResults([]);
    setTotal(0);
    setLastPage(1);
    setSelected(undefined);
    setDetail(undefined);
    setDetailError("");
    setLoadingDetail(false);
    const kinds: LegalKind[] = nextFilter === "all" ? ["law", "case"] : [nextFilter];
    const responses = await Promise.allSettled(kinds.map((kind) => lookup<LegalSearch>(
      new URLSearchParams({ kind, q: nextQuery, page: String(nextPage) }), controller.signal,
    )));
    if (controller.signal.aborted) return;
    const items = responses.flatMap((response) => response.status === "fulfilled" ? [response.value] : []);
    const errors = responses.flatMap((response, index) => response.status === "rejected"
      ? [labels[kinds[index]] + " · " + (response.reason instanceof Error ? response.reason.message : messages.unavailable)] : []);
    const nextResults = items.flatMap(({ results }) => results);
    setResults(nextResults);
    setTotal(items.reduce((sum, item) => sum + item.total, 0));
    setLastPage(Math.max(1, ...items.map(({ total }) => Math.ceil(total / legalPageSize))));
    setSearchErrors(errors);
    setSearching(false);
    if (nextResults[0]) void selectResult(nextResults[0], nextQuery);
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (input.trim()) void runSearch(input.trim(), filter, 1);
  }

  function reset() {
    searchRequest.current?.abort();
    detailRequest.current?.abort();
    setInput("");
    setFilter("all");
    setQuery("");
    setPage(1);
    setResults([]);
    setTotal(0);
    setLastPage(1);
    setSearching(false);
    setSearchErrors([]);
    setSelected(undefined);
    setDetail(undefined);
    setDetailError("");
    setLoadingDetail(false);
  }

  const sectionIndex = detail ? detail.sections.findIndex(({ id }) => id === sectionId) : -1;
  const section = sectionIndex >= 0 ? detail?.sections[sectionIndex] : undefined;
  const terms = searchTerms(query);
  const moveSection = (step: number) => {
    const next = detail?.sections[sectionIndex + step];
    if (next) setSectionId(next.id);
  };
  const countLabel = searching ? "검색 중" : query && (total > 0 || !searchErrors.length)
    ? (searchErrors.length ? "불러온 범위 " : "") + total.toLocaleString("ko-KR") + "건" : undefined;

  return <SupportPage title={supportSections.law} description="현행 법령의 조문과 공개 판례를 검색하고 공식 원문을 확인합니다.">
    <form className={css.searchBar} role="search" onSubmit={submit}>
      <label className={css.searchInput}><Icon name="search" />
        <input type="search" aria-label="법령·판례 검색어" placeholder="법령명, 조문 번호, 판례 사건번호 또는 키워드"
          value={input} maxLength={120} onChange={(event) => setInput(event.target.value)} />
      </label>
      <button type="submit" className={styles.primary} disabled={!input.trim()}>검색<Icon name="search-white" /></button>
      <button type="button" className={styles.button} onClick={reset}>초기화</button>
    </form>
    <div className={css.choices} role="group" aria-label="자료 유형">
      {filters.map(({ value, label }) => <button key={value} type="button" aria-pressed={filter === value} onClick={() => {
        if (value === filter) return;
        setFilter(value);
        if (query) void runSearch(query, value, 1);
      }}>{label}</button>)}
    </div>
    <div className={lawCss.workspace}>
      <Panel title="검색 결과" aside={<small role="status">{countLabel}</small>}>
        {searchErrors.length > 0 && <div role="alert" className={lawCss.status}>
          {searchErrors.map((error) => <p key={error}>{error}</p>)}
          <SupportLink href="https://www.law.go.kr/" icon="external" external>국가법령정보센터에서 검색</SupportLink>
        </div>}
        {!query && <p className={lawCss.status}>검색어를 입력하고 검색을 눌러 주세요.</p>}
        {query && !searching && !results.length && !searchErrors.length && <p className={lawCss.status}>검색 결과가 없습니다.</p>}
        {results.length > 0 && <ul className={lawCss.results}>{results.map((result) => {
          const active = selected?.id === result.id && selected.kind === result.kind;
          return <li key={result.kind + ":" + result.id}>
            <button type="button" aria-pressed={active} aria-controls="legal-reference-detail" onClick={() => { void selectResult(result, query); }}>
              <span className={lawCss.resultHead}>
                <span className={lawCss.kind} data-kind={result.kind}>{labels[result.kind]}</span>
                <strong><Highlight text={result.title} terms={terms} /></strong>
              </span>
              {result.subtitle && <small>{result.subtitle}</small>}
            </button>
          </li>;
        })}</ul>}
        {!searching && query && (page > 1 || lastPage > 1) && <nav className={lawCss.pagination} aria-label="검색 결과 페이지">
          <button type="button" className={styles.button} disabled={page <= 1} onClick={() => { void runSearch(query, filter, page - 1); }}>이전</button>
          <span>{page}쪽</span>
          <button type="button" className={styles.button} disabled={page >= lastPage} onClick={() => { void runSearch(query, filter, page + 1); }}>다음</button>
        </nav>}
      </Panel>
      <section id="legal-reference-detail" className={lawCss.detail} aria-label="자료 본문" aria-busy={loadingDetail}>
        {selected ? <>
          <div className={lawCss.detailHeader}>
            <div><span className={lawCss.kind} data-kind={selected.kind}>{labels[selected.kind]}</span><h2>{detail?.title ?? selected.title}</h2>
              <p>{detail?.subtitle || selected.subtitle}</p></div>
            <SupportLink href={selected.url} icon="external" external>공식 원문</SupportLink>
          </div>
          {loadingDetail && <p role="status" className={lawCss.status}>본문을 불러오는 중입니다.</p>}
          {detailError && <p role="alert" className={lawCss.status}>{detailError}</p>}
          {detail && !detail.sections.length && <p className={lawCss.status}>표시할 본문이 없습니다. 공식 원문을 확인해 주세요.</p>}
          {section && <div className={lawCss.reading}>
            <div className={lawCss.sectionBar}>
              <label className={lawCss.sectionPicker}>{selected.kind === "law" ? "조문 목차" : "판례 목차"}
                <select value={sectionId} onChange={(event) => setSectionId(event.target.value)}>
                  {detail?.sections.map((item) => <option key={item.id} value={item.id}>{item.title}</option>)}
                </select>
              </label>
              {detail && detail.sections.length > 1 && <div className={lawCss.sectionNav}>
                <button type="button" className={styles.button} disabled={sectionIndex <= 0} onClick={() => moveSection(-1)}>이전</button>
                <span>{sectionIndex + 1} / {detail.sections.length}</span>
                <button type="button" className={styles.button} disabled={sectionIndex >= detail.sections.length - 1} onClick={() => moveSection(1)}>다음</button>
              </div>}
            </div>
            <article className={lawCss.document}>
              <header className={lawCss.documentHeader}>
                <h3>{section.title}</h3>
                {section.date && selected.kind === "law" && <small>조문 시행일 {section.date}</small>}
              </header>
              {section.paragraphs.flatMap(({ text, level }, index) => textBlocks(text).map((block, part) =>
                <p key={index + "-" + part} className={lawCss.paragraph} data-level={Math.min(level, 3)}>
                  <Highlight text={block} terms={terms} />
                </p>))}
            </article>
          </div>}
        </> : <p className={lawCss.status}>검색 결과를 선택하면 이곳에 본문이 표시됩니다.</p>}
      </section>
    </div>
  </SupportPage>;
}