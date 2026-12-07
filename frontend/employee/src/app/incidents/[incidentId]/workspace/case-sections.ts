export const caseSections = [
  { key: "analysis", label: "AI 분석 종합" },
  { key: "evidence", label: "증빙자료 검토" },
  { key: "transactions", label: "피해 거래 대조" },
  { key: "supplements", label: "보완 요청 및 이력" },
  { key: "refund", label: "환급 심사" },
  { key: "compensation", label: "자율배상 심사" },
] as const;

export type CaseSection = (typeof caseSections)[number]["key"] | "timeline";

export function parseCaseSection(value: string | null): CaseSection {
  return caseSections.find((section) => section.key === value)?.key ?? "analysis";
}

export function caseSectionHref(incidentId: string, section: CaseSection) {
  const path = `/incidents/${encodeURIComponent(incidentId)}`;
  if (section === "timeline") return `${path}#analysis-timeline`;
  return section === "analysis" ? path : `${path}?section=${section}`;
}
