"use client";

import { useState, type FormEvent } from "react";
import { supportSections } from "../support-routes";
import styles from "../page.module.css";
import { lawArticles, precedents } from "./reference-data";
import { Icon, Panel, SupportLink, SupportPage } from "./support-ui";
import css from "./support.module.css";

const defaultKeyword = "보이스피싱";
const recommendations = [
  { label: "피해구제 신청 자료 찾기", query: "피해구제", article: lawArticles[0].title,
    detail: "피해구제 신청 대상과 접수 창구를 제3조에서 확인하고 업무 지침·서식에서 신청서를 확인하세요." },
  { label: "지급정지 근거 찾기", query: "지급정지", article: lawArticles[1].title,
    detail: "제4조에서 지급정지 사유와 통지 대상을, 관련 판례에서 계좌 명의인의 소명 기준을 확인하세요." },
  { label: "이의제기 판례 찾기", query: "이의제기", article: lawArticles[2].title,
    detail: "제7조에서 이의제기 사유와 기간을, 관련 판례에서 명의인의 증명책임과 중대한 과실 판단을 확인하세요." },
];

function searchable(text: string) {
  return text.toLowerCase().replace(/[^\p{L}\p{N}]/gu, "");
}

export function LawReference() {
  const [input, setInput] = useState(defaultKeyword);
  const [query, setQuery] = useState(defaultKeyword);
  const [articleTitle, setArticleTitle] = useState("");
  const [topic, setTopic] = useState(0);
  const [recommendation, setRecommendation] = useState<string>();
  const words = query.split(/\s+/).map(searchable).filter(Boolean);
  const matches = (...fields: string[]) => words.every((word) => searchable(fields.join(" ")).includes(word));
  const articles = lawArticles.filter(({ title, tab, source, keywords, summary }) => matches(title, tab, source, keywords, summary));
  const cases = precedents.filter(({ title, source, keywords }) => matches(title, source, keywords));
  const article = articles.find(({ title }) => title === articleTitle) ?? articles[0];
  const lawCount = new Set(articles.map(({ source }) => source)).size;

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setQuery(input.trim());
    setArticleTitle("");
    setRecommendation(undefined);
  }

  function applyRecommendation() {
    const item = recommendations[topic];
    setInput(item.query);
    setQuery(item.query);
    setArticleTitle(item.article);
    setRecommendation(item.detail);
  }

  return <SupportPage title={supportSections.law} description="보이스피싱 관련 조문을 화면에서 읽고, 공식 판례와 함께 확인합니다.">
    <form className={css.searchBar} role="search" onSubmit={search}>
      <label className={css.searchInput}><Icon name="search" />
        <input type="search" aria-label="법령·판례 검색어" placeholder="법령명, 조문, 사건번호 검색" value={input}
          onChange={(event) => setInput(event.target.value)} /></label>
      <button type="submit" className={styles.primary}>검색<Icon name="search-white" /></button>
      <button type="button" className={styles.button} onClick={() => {
        setInput("");
        setQuery("");
        setArticleTitle("");
        setTopic(0);
        setRecommendation(undefined);
      }}>초기화</button>
      <span className={css.muted}>보이스피싱 시연</span>
    </form>
    <Panel title="관련 법령" description={`${query || "전체"} 검색 결과 · 법률 ${lawCount}건 · 조문 ${articles.length}개`}
      aside={<small>출처 · 국가법령정보센터</small>}>
      {article ? <>
        <div className={css.choices} role="group" aria-label="조문 선택">
          {articles.map(({ title, tab }) => <button key={title} type="button" aria-pressed={article.title === title}
            aria-controls="law-article" onClick={() => setArticleTitle(title)}>{tab}</button>)}
        </div>
        <article className={css.lawArticle} id="law-article" aria-live="polite">
          <SupportLink href={article.url} icon="external" external>공식 원문</SupportLink>
          <h3>{article.title}</h3><small>{article.source}</small>
          <p className={css.excerpt}><strong>요약</strong> {article.excerpt}</p>
          <p>조문 안내 · {article.summary}</p>
        </article>
      </> : <p className={css.empty} role="status">검색 결과가 없습니다. 조문 번호나 다른 검색어를 입력해 보세요.</p>}
    </Panel>
    <Panel title="관련 판례 확인하기" aside={<small>국가법령정보센터 · 판결 전문</small>}>
      {cases.length ? <ul className={css.precedents}>{cases.map(({ title, source, url }) =>
        <li key={title}><a href={url} target="_blank" rel="noopener noreferrer" aria-label={`${title} (새 탭)`}>
          <div><strong>{title}</strong><small>{source}</small></div><Icon name="external" />
        </a></li>)}</ul> : <p className={css.empty}>선택한 검색어와 일치하는 판례가 없습니다.</p>}
    </Panel>
    <section className={css.recommendations}>
      <header className={css.panelHeading}><div><h2><Icon name="spark" />AI 자료 찾기</h2>
        <p>주제별로 확인할 공식 자료를 추천합니다.</p></div><small>추천 흐름 시연</small></header>
      <div className={css.recommendationActions}>
        <div className={css.choices} role="group" aria-label="추천 주제">{recommendations.map(({ label }, index) =>
          <button type="button" key={label} aria-pressed={topic === index} onClick={() => {
            setTopic(index);
            setRecommendation(undefined);
          }}>{label}</button>)}</div>
        <button type="button" onClick={applyRecommendation}>AI 자료 찾기<Icon name="spark-white" /></button>
      </div>
      <p className={css.recommendationResult} aria-live="polite">{recommendation ?? "관심 주제를 선택하면 관련 조문이나 판례와 함께 확인할 지점을 안내합니다."}</p>
    </section>
  </SupportPage>;
}
