import { analysisHref } from "./analysis-routes";
import { caseReviewHref } from "./case-review-routes";
import { compensationApplicationHref } from "./compensation-application-routes";
import { damageReviewHref } from "./damage-review-routes";
import { supplementHref } from "./supplement-routes";

export const prototype = (node: string) =>
  `https://www.figma.com/proto/6u1INt3feVbdQflUPx1qB0/WithWon?node-id=${node.replace(":", "-")}`;

export const demoDetail = "/incidents/125";

export const employeeMenu = [
  ["사건 조회·배정", "/"],
  ["AI 분석·증빙 검토", analysisHref("125")],
  ["보완 요청·재제출", supplementHref("125")],
  ["피해환급 심사", damageReviewHref("125")],
  ["자율배상 심사", compensationApplicationHref("125")],
  ["결과 통지·종결", caseReviewHref("125")],
] as const;

export const expertMenu = [
  ["업무 지침·서식", "399:8"],
  ["법령·판례 조회", "399:134"],
  ["권한·보안 안내", "399:229"],
  ["관련 사이트 바로가기", "399:338"],
] as const;

