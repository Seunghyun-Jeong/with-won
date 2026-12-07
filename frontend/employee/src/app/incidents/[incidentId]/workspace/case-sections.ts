export const caseSections = [
  { key: "analysis", label: "AI 분석 종합", core: true },
  { key: "timeline", label: "사건 타임라인", core: true },
  { key: "evidence", label: "증빙자료 검토", core: true },
  { key: "transactions", label: "피해 거래 대조", core: false },
  { key: "supplements", label: "보완 요청 및 이력", core: false },
  { key: "refund", label: "환급 심사", core: false },
  { key: "compensation", label: "자율배상 심사", core: true },
  { key: "report", label: "심사 보고서", core: false },
] as const;

export type CaseSection = (typeof caseSections)[number]["key"];

export function parseCaseSection(value: string | null): CaseSection {
  return caseSections.find((section) => section.key === value)?.key ?? "analysis";
}

export function caseSectionHref(incidentId: string, section: CaseSection) {
  const path = `/incidents/${encodeURIComponent(incidentId)}`;
  return section === "analysis" ? path : `${path}?section=${section}`;
}
