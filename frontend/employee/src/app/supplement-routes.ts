export const supplementScreens = [
  "compose", "send-confirm", "waiting", "history", "refund-resume", "leave-confirm",
  "compensation-compose", "compensation-send-confirm", "compensation-sent",
  "compensation-waiting", "compensation-review", "compensation-resume", "compensation-resumed",
] as const;

export type SupplementScreen = typeof supplementScreens[number];

export function supplementHref(incidentId: string, screen: SupplementScreen = "compose") {
  return `/incidents/${encodeURIComponent(incidentId)}/supplements/${screen}`;
}
