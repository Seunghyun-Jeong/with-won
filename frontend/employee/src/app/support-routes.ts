export const supportSections = {
  guidelines: "업무 지침·서식",
  law: "법령·판례 조회",
  permissions: "권한·보안 안내",
  sites: "관련 사이트 바로가기",
  faq: "자주 묻는 질문",
  retention: "자료별 보관기간",
} as const;

export type SupportSection = keyof typeof supportSections;

export function supportHref(section: SupportSection) {
  return `/support/${section}`;
}

export const supportContactsHref = `${supportHref("faq")}?view=contacts`;
