import { legalPageSize, splitLawQuery, type LegalDetail, type LegalKind, type LegalSearch, type LegalSection } from "../../support/legal-reference-types";

const origin = "https://www.law.go.kr";
type JsonRecord = Record<string, unknown>;
type Operation = "lawSearch.do" | "lawService.do";

export class LawOpenApiError extends Error {
  constructor(readonly reason: "provider_access" | "unavailable") {
    super(reason);
  }
}

const record = (value: unknown): JsonRecord => value && typeof value === "object" && !Array.isArray(value)
  ? value as JsonRecord : {};
const list = (value: unknown) => (Array.isArray(value) ? value : value ? [value] : []).map(record);
const string = (value: unknown): string => typeof value === "string" || typeof value === "number" ? String(value) : "";
const numericId = (value: string) => /^\d{1,12}$/.test(value);

function plain(value: unknown): string {
  if (Array.isArray(value)) return value.map(plain).filter(Boolean).join("\n");
  return string(value).replace(/<br\s*\/?>|<\/(?:p|div|li)>/gi, "\n")
    .replace(/<\/?[a-z][^>]*>/gi, "")
    .replace(/&(?:nbsp|amp|lt|gt|quot|#39);/g, (entity) => ({
      "&nbsp;": " ", "&amp;": "&", "&lt;": "<", "&gt;": ">", "&quot;": "\"", "&#39;": "'",
    })[entity] ?? entity).trim();
}

function dateLabel(value: unknown) {
  const date = string(value);
  return /^\d{8}$/.test(date) ? date.replace(/^(\d{4})(\d{2})(\d{2})$/, "$1.$2.$3.") : date;
}

async function request(operation: Operation, kind: LegalKind, oc: string, parameters: Record<string, string>) {
  const url = new URL("/DRF/" + operation, origin);
  url.search = new URLSearchParams({ OC: oc, type: "JSON", target: kind === "law" ? "eflaw" : "prec", ...parameters }).toString();
  const response = await fetch(url, {
    cache: "no-store", redirect: "error", signal: AbortSignal.timeout(9000),
  });
  if (!response.ok) throw new LawOpenApiError("unavailable");
  const data = record(await response.json());
  const providerError = string(data.result) + " " + string(data.msg);
  if (/사용자.{0,12}검증|등록된 사용자|서버장비|인증키|인증에 실패|접근 권한/.test(providerError)) {
    throw new LawOpenApiError("provider_access");
  }
  if (data.result || data.msg) throw new LawOpenApiError("unavailable");
  return data;
}

export async function searchLegal(kind: LegalKind, oc: string, query: string, page: number): Promise<LegalSearch> {
  const range = { page: String(page), display: String(legalPageSize) };
  const caseNumber = query.replace(/\s+/g, "");
  const isCaseNumber = /^\d{4}[가-힣]{1,5}\d{1,12}$/.test(caseNumber);
  const lawName = splitLawQuery(query).name;
  const filters: Record<string, string> = kind === "law"
    ? { nw: "3", query: lawName, search: "1" }
    : isCaseNumber ? { nb: caseNumber } : { query, search: "2" };

  let data = await request("lawSearch.do", kind, oc, { ...range, ...filters });
  let search = record(data[kind === "law" ? "LawSearch" : "PrecSearch"]);
  if (kind === "law" && !splitLawQuery(query).article && string(search.totalCnt) === "0") {
    data = await request("lawSearch.do", kind, oc, { ...range, nw: "3", query: lawName, search: "2" });
    search = record(data.LawSearch);
  }

  const count = string(search.totalCnt);
  if (!/^\d+$/.test(count)) throw new LawOpenApiError("unavailable");
  const total = Number(count);
  const results = list(search[kind === "law" ? "law" : "prec"]).flatMap((row) => {
    const id = string(row[kind === "law" ? "법령일련번호" : "판례일련번호"]);
    const title = plain(row[kind === "law" ? "법령명한글" : "사건명"]);
    if (!numericId(id) || !title) return [];

    const effectiveDate = string(row.시행일자);
    const subtitle = kind === "law"
      ? [plain(row.법령구분명), effectiveDate && "시행 " + dateLabel(effectiveDate)].filter(Boolean).join(" · ")
      : [plain(row.법원명), dateLabel(row.선고일자), plain(row.사건번호)].filter(Boolean).join(" · ");
    const url = kind === "law" ? origin + "/LSW/lsInfoP.do?lsiSeq=" + id : origin + "/LSW/precInfoP.do?precSeq=" + id;
    return [{ id, kind, title, subtitle, url, ...(kind === "law" ? { effectiveDate } : {}) }];
  });
  if (total > (page - 1) * legalPageSize && results.length === 0) throw new LawOpenApiError("unavailable");
  return { results, total };
}

function articleParagraphs(article: JsonRecord, paragraphs: LegalSection["paragraphs"] = [], level = 0) {
  const text = plain(article[["조문내용", "항내용", "호내용", "목내용"][level]]);
  if (text) paragraphs.push({ text, level });
  const child = ["항", "호", "목"][level];
  if (child) for (const item of list(article[child])) articleParagraphs(item, paragraphs, level + 1);
  return paragraphs;
}

export async function getLegalDetail(kind: LegalKind, oc: string, id: string, effectiveDate: string): Promise<LegalDetail> {
  if (kind === "case") {
    const data = await request("lawService.do", kind, oc, { ID: id });
    const item = record(data.PrecService ?? data.판례정보);
    const title = plain(item.사건명);
    if (!title) throw new LawOpenApiError("unavailable");
    const fields = ["판시사항", "판결요지", "참조조문", "참조판례", "판례내용"];
    const sections = fields.flatMap((field, index) => {
      const text = plain(item[field]);
      return text ? [{ id: field, title: index === 4 ? "판결 전문" : field, paragraphs: [{ text, level: 0 }] }] : [];
    });
    return { title, subtitle: [plain(item.법원명), dateLabel(item.선고일자), plain(item.사건번호)].filter(Boolean).join(" · "), sections };
  }

  const data = await request("lawService.do", kind, oc, { MST: id, efYd: effectiveDate });
  const law = record(data.법령);
  const info = record(law.기본정보);
  const title = plain(info.법령명_한글);
  if (!title) throw new LawOpenApiError("unavailable");
  const sections = list(record(law.조문).조문단위).flatMap((article) => {
    const number = Number(string(article.조문번호));
    const branch = Number(string(article.조문가지번호));
    if (!number || string(article.조문여부) === "전문") return [];
    const heading = ["제" + number + "조" + (branch ? "의" + branch : ""), plain(article.조문제목)].filter(Boolean).join(" ");
    return [{ id: number + "-" + branch, title: heading, date: dateLabel(article.조문시행일자), paragraphs: articleParagraphs(article) }];
  });
  return { title, subtitle: [plain(record(info.법종구분).content) || plain(info.법종구분), "시행 " + dateLabel(info.시행일자 || effectiveDate)].filter(Boolean).join(" · "), sections };
}
