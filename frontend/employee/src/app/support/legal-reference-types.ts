export type LegalKind = "law" | "case";
export type LegalResult = {
  id: string;
  kind: LegalKind;
  title: string;
  subtitle: string;
  url: string;
  effectiveDate?: string;
};

export type LegalSearch = { results: LegalResult[]; total: number };

export type LegalSection = {
  id: string;
  title: string;
  date?: string;
  paragraphs: { text: string; level: number }[];
};

export type LegalDetail = { title: string; subtitle: string; sections: LegalSection[] };

export const legalPageSize = 12;

export function splitLawQuery(query: string) {
  const match = /^(.*?)\s*제\s*(\d{1,4})\s*조(?:\s*의\s*(\d{1,2}))?$/.exec(query);
  return { name: match?.[1].trim() || query, article: match?.[1].trim() ? Number(match[2]) + "-" + Number(match[3] ?? 0) : undefined };
}
