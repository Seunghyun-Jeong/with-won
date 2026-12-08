export const compensationApplicationScreens = ["review", "versions", "confirm"] as const;

export type CompensationApplicationScreen = typeof compensationApplicationScreens[number];

export function compensationApplicationHref(incidentId: string, screen: CompensationApplicationScreen = "review") {
  return `/incidents/${encodeURIComponent(incidentId)}/compensation-application/${screen}`;
}
