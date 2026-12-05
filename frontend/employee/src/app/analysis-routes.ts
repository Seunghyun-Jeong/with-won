export const analysisScreens = {
  "overview": { node: "62:2830", title: "AI 분석 결과·증빙 검토" },
  "approval": { node: "402:29", title: "AI 근거 검토·승인" },
  "similar": { node: "409:1477", title: "AI 유사사례 검색·비교" },
  "security": { node: "560:1087", title: "은행 보안 기록 상세" },
  "memo": { node: "287:1515", title: "담당자 메모" },
  "reanalysis": { node: "361:8", title: "AI 재분석 요청·타임라인 검토" },
  "history": { node: "564:502", title: "AI 분석 변경 이력" },
  "pdf": { node: "266:8", title: "증빙 원본 · PDF" },
  "transfer": { node: "266:1010", title: "증빙 원본 · 이체확인증" },
  "chat": { node: "266:1479", title: "증빙 원본 · 대화 캡처" },
  "audio": { node: "266:483", title: "증빙 원본 · 녹음" },
  "identity": { node: "287:8", title: "신분증 원본 확인" },
  "application": { node: "287:511", title: "신분증과 신청 정보 대조" },
  "discrepancy": { node: "287:1013", title: "증빙 불일치 대조 · 근거 강조 켬" },
  "discrepancy-plain": { node: "287:1986", title: "증빙 불일치 대조 · 근거 강조 끔" },
  "classification": { node: "560:1017", title: "증빙자료 분류 수정" },
  "classification-type": { node: "576:1038", title: "증빙자료 유형 변경" },
  "classification-confirm": { node: "560:1551", title: "분류 변경 저장 확인" },
  "timeline": { node: "560:944", title: "사건 타임라인 편집" },
  "timeline-confirm": { node: "560:1502", title: "타임라인 변경 저장 확인" },
  "timeline-add": { node: "576:904", title: "타임라인 항목 추가" },
  "timeline-added": { node: "578:799", title: "타임라인 항목 추가 완료" },
  "timeline-remove": { node: "576:971", title: "타임라인 항목 제외" },
  "timeline-removed": { node: "578:857", title: "타임라인 항목 제외 완료" },
} as const;

export type AnalysisScreen = keyof typeof analysisScreens;

export const compactScreens = [
  "security", "history", "classification", "classification-type", "classification-confirm",
  "timeline", "timeline-confirm", "timeline-add", "timeline-added", "timeline-remove", "timeline-removed",
] as const;
export type CompactScreen = typeof compactScreens[number];

export const dialogScreens = ["memo", "pdf", "transfer", "chat", "audio", "identity", "application", "discrepancy", "discrepancy-plain"] as const;
export type DialogScreen = typeof dialogScreens[number];

// 실제 모드에서는 이 화면들이 데모 원본이라 보여 주지 않고 사건 상세의 증빙 원본으로 보낸다.
export const demoOriginalScreens: readonly string[] = dialogScreens.filter((screen) => !["memo", "discrepancy", "discrepancy-plain"].includes(screen));

export function analysisHref(incidentId: string, screen: AnalysisScreen = "overview") {
  return `/incidents/${encodeURIComponent(incidentId)}/analysis/${screen}`;
}
