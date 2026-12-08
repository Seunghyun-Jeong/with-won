export const damageReviewScreens = [
  "overview", "select", "confirm", "select-one", "confirm-one", "confirmed", "review",
] as const;

export type DamageReviewScreen = typeof damageReviewScreens[number];

export function damageReviewHref(incidentId: string, screen: DamageReviewScreen = "overview") {
  return `/incidents/${encodeURIComponent(incidentId)}/damage-review/${screen}`;
}
