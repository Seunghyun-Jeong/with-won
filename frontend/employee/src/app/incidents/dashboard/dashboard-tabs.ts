export const dashboardTabs = [
  { key: "all", label: "전체 사건" },
  { key: "mine", label: "내 담당 사건" },
  { key: "waiting", label: "보완 대기 사건" },
  { key: "unassigned", label: "미배정 사건" },
] as const;

export type DashboardTab = (typeof dashboardTabs)[number]["key"];

export function parseDashboardTab(value: string | null): DashboardTab {
  return dashboardTabs.find((tab) => tab.key === value)?.key ?? "all";
}

export function dashboardTabHref(tab: DashboardTab) {
  return `/?tab=${tab}`;
}
