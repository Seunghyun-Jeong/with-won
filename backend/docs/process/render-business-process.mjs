import { writeFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";

const outputDir = dirname(fileURLToPath(import.meta.url));
const width = 1980;
const height = 1114;
const svg = [];

const colors = {
  navy: "#17375e",
  blue: "#1769aa",
  line: "#527fc9",
  pale: "#e7f0fa",
  pale2: "#f5f8fc",
  lane: "#fbfdff",
  laneAlt: "#f6f9fd",
  green: "#e8f6ed",
  greenStroke: "#23824b",
  yellow: "#fff4d6",
  yellowStroke: "#c88b17",
  red: "#fff0ef",
  redStroke: "#c9423a",
  gray: "#6b7280",
};

function esc(value) {
  return String(value).replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;");
}

function rect(x, y, w, h, fill, stroke, rx = 0, strokeWidth = 2) {
  svg.push('<rect x="' + x + '" y="' + y + '" width="' + w + '" height="' + h + '" rx="' + rx + '" fill="' + fill + '" stroke="' + stroke + '" stroke-width="' + strokeWidth + '"/>');
}

function line(x1, y1, x2, y2, stroke = colors.navy, strokeWidth = 2) {
  svg.push('<line x1="' + x1 + '" y1="' + y1 + '" x2="' + x2 + '" y2="' + y2 + '" stroke="' + stroke + '" stroke-width="' + strokeWidth + '"/>');
}

function text(x, y, lines, options = {}) {
  const values = Array.isArray(lines) ? lines : [lines];
  const anchor = options.anchor || "middle";
  const size = options.size || 24;
  const weight = options.weight || 600;
  const fill = options.fill || "#1f2937";
  const lineHeight = options.lineHeight || Math.round(size * 1.2);
  const start = y - ((values.length - 1) * lineHeight) / 2;
  svg.push('<text x="' + x + '" y="' + start + '" text-anchor="' + anchor + '" dominant-baseline="middle" font-family="Pretendard, Apple SD Gothic Neo, Noto Sans KR, sans-serif" font-size="' + size + '" font-weight="' + weight + '" fill="' + fill + '">');
  values.forEach((value, index) => {
    svg.push('<tspan x="' + x + '" dy="' + (index === 0 ? 0 : lineHeight) + '">' + esc(value) + '</tspan>');
  });
  svg.push('</text>');
}

function processNode(cx, cy, w, h, lines, options = {}) {
  rect(cx - w / 2, cy - h / 2, w, h, options.fill || colors.pale, options.stroke || colors.navy, options.rx || 3, options.strokeWidth || 2);
  text(cx, cy, lines, { size: options.size || 22, weight: options.weight || 650, fill: options.textFill || "#1f2937", lineHeight: options.lineHeight || 27 });
}

function decisionNode(cx, cy, w, h, lines, options = {}) {
  const points = [cx + ',' + (cy - h / 2), (cx + w / 2) + ',' + cy, cx + ',' + (cy + h / 2), (cx - w / 2) + ',' + cy].join(' ');
  svg.push('<polygon points="' + points + '" fill="' + (options.fill || colors.pale) + '" stroke="' + (options.stroke || colors.navy) + '" stroke-width="2"/>');
  text(cx, cy, lines, { size: options.size || 20, weight: 700, lineHeight: 24 });
}

function circleNode(cx, cy, radius, isEnd = false) {
  svg.push('<circle cx="' + cx + '" cy="' + cy + '" r="' + radius + '" fill="' + colors.pale + '" stroke="' + colors.navy + '" stroke-width="' + (isEnd ? 5 : 2) + '"/>');
  if (isEnd) svg.push('<circle cx="' + cx + '" cy="' + cy + '" r="' + (radius - 6) + '" fill="none" stroke="#ffffff" stroke-width="2"/>');
}

function path(points, options = {}) {
  const d = points.map((point, index) => (index === 0 ? 'M ' : 'L ') + point[0] + ' ' + point[1]).join(' ');
  svg.push('<path d="' + d + '" fill="none" stroke="' + (options.stroke || colors.line) + '" stroke-width="' + (options.width || 2.5) + '" stroke-linejoin="round" stroke-linecap="round" marker-end="url(#arrow)"/>');
  if (options.label) {
    const labelX = options.labelX;
    const labelY = options.labelY;
    const labelWidth = Math.max(32, options.label.length * 16 + 18);
    rect(labelX - labelWidth / 2, labelY - 16, labelWidth, 30, "#ffffff", "#ffffff", 4, 0);
    text(labelX, labelY, options.label, { size: 18, weight: 750, fill: options.labelFill || colors.navy });
  }
}

svg.push('<?xml version="1.0" encoding="UTF-8"?>');
svg.push('<svg xmlns="http://www.w3.org/2000/svg" width="' + width + '" height="' + height + '" viewBox="0 0 ' + width + ' ' + height + '">');
svg.push('<defs>');
svg.push('<pattern id="grid" width="40" height="40" patternUnits="userSpaceOnUse"><path d="M 40 0 L 0 0 0 40" fill="none" stroke="#e8edf3" stroke-width="1"/></pattern>');
svg.push('<marker id="arrow" markerWidth="10" markerHeight="10" refX="9" refY="5" orient="auto" markerUnits="userSpaceOnUse"><path d="M0,0 L0,10 L9,5 z" fill="' + colors.line + '"/></marker>');
svg.push('</defs>');
svg.push('<rect width="100%" height="100%" fill="#ffffff"/>');
svg.push('<rect width="100%" height="100%" fill="url(#grid)"/>');

rect(38, 20, 1904, 74, "#ffffff", "#111827", 0, 4);
text(990, 57, "보이스피싱 피해구제 통합 비즈니스 프로세스", { size: 34, weight: 800, fill: "#111827" });

circleNode(86, 150, 18, false);
text(118, 150, "시작", { anchor: "start", size: 19, weight: 650 });
circleNode(226, 150, 18, true);
text(258, 150, "종료", { anchor: "start", size: 19, weight: 650 });
processNode(410, 150, 130, 48, "실행", { size: 19 });
decisionNode(585, 150, 116, 54, "조건", { size: 18 });
text(690, 137, ["※ 자료가 부족하면 보완 요청 단계로 돌아갑니다.", "※ 환급과 자율배상은 신청 내용에 따라 동시에 진행될 수 있습니다."], { anchor: "start", size: 18, weight: 500, fill: colors.gray, lineHeight: 26 });

const laneX = 40;
const laneW = 1920;
const laneLabelW = 95;
const lanes = [
  { lines: ["고객"], y: 220, h: 160 },
  { lines: ["AI", "시스템"], y: 380, h: 160 },
  { lines: ["담당", "직원"], y: 540, h: 240 },
  { lines: ["금융", "감독원"], y: 780, h: 150 },
  { lines: ["영업점"], y: 930, h: 150 },
];

lanes.forEach((lane, index) => {
  rect(laneX, lane.y, laneW, lane.h, index % 2 ? colors.laneAlt : colors.lane, colors.navy, 0, 1.7);
  rect(laneX, lane.y, laneLabelW, lane.h, index % 2 ? "#276fb3" : "#3f78c5", colors.navy, 0, 1.7);
  text(laneX + laneLabelW / 2, lane.y + lane.h / 2, lane.lines, { size: 22, weight: 750, fill: "#ffffff", lineHeight: 27 });
});

// Main path and feedback loop. Lines are drawn first so nodes stay legible above them.
path([[163, 300], [200, 300]]);
path([[360, 300], [395, 300]]);
path([[565, 300], [575, 300], [575, 460], [580, 460]]);
path([[720, 460], [735, 460]]);
path([[885, 460], [910, 460], [910, 610]]);
path([[1030, 610], [1040, 610]]);
path([[1180, 610], [1200, 610]]);
path([[1320, 610], [1340, 610]], { label: "Y", labelX: 1330, labelY: 582, labelFill: colors.greenStroke });
path([[1260, 648], [1260, 714]], { label: "N", labelX: 1288, labelY: 680, labelFill: colors.redStroke });
path([[1195, 735], [900, 735], [900, 340], [905, 340]]);
path([[980, 365], [980, 455]]);
path([[1045, 480], [1110, 480], [1110, 583]], { label: "재검토", labelX: 1075, labelY: 514 });

// Refund and autonomous-compensation branches.
path([[1430, 610], [1460, 610], [1460, 597]]);
path([[1430, 610], [1445, 610], [1445, 690], [1450, 690]]);
path([[1450, 570], [1445, 570], [1445, 855], [1440, 855]]);
path([[1600, 855], [1595, 855], [1595, 525], [1705, 525], [1705, 570], [1710, 570]]);
path([[1590, 690], [1600, 690]]);
path([[1700, 690], [1710, 690]], { label: "Y", labelX: 1705, labelY: 664, labelFill: colors.greenStroke });
path([[1650, 725], [1650, 735], [1860, 735]], { label: "N", labelX: 1680, labelY: 712, labelFill: colors.redStroke });

// Branch payout and closure.
path([[1830, 570], [1955, 570], [1955, 1005], [1845, 1005]]);
path([[1770, 717], [1770, 975]]);
path([[1695, 1005], [1640, 1005], [1640, 770], [1860, 770]]);
path([[1905, 718], [1905, 350], [1870, 350], [1870, 327]]);
path([[1930, 300], [1940, 300]]);

// Nodes.
circleNode(145, 300, 18, false);
processNode(280, 300, 160, 56, ["사건 접수", "환급·자율배상 신청"], { size: 20, lineHeight: 24 });
processNode(480, 300, 170, 56, ["증빙자료", "피해 거래 제출"], { size: 20, lineHeight: 24 });

processNode(650, 460, 140, 56, ["AI 분석", "작업 실행"], { fill: "#e8f2ff", stroke: colors.blue, size: 20, lineHeight: 24 });
processNode(810, 460, 150, 56, ["사실·근거", "타임라인 생성"], { fill: "#e8f2ff", stroke: colors.blue, size: 20, lineHeight: 24 });

processNode(970, 610, 120, 54, "담당자 배정", { size: 20 });
processNode(1110, 610, 140, 54, ["증빙·거래", "분석 결과 검토"], { size: 19, lineHeight: 23 });
decisionNode(1260, 610, 120, 76, "자료 충분?", { fill: colors.yellow, stroke: colors.yellowStroke, size: 19 });
processNode(1260, 735, 130, 42, "보완 요청", { fill: colors.red, stroke: colors.redStroke, size: 19 });
processNode(980, 340, 150, 50, "보완자료 제출", { fill: colors.red, stroke: colors.redStroke, size: 20 });
processNode(980, 480, 130, 50, "AI 재분석", { fill: "#e8f2ff", stroke: colors.blue, size: 20 });

decisionNode(1385, 610, 90, 76, ["신청", "절차"], { fill: colors.yellow, stroke: colors.yellowStroke, size: 18, lineHeight: 21 });
processNode(1520, 570, 140, 54, "금융감독원 제출", { size: 19 });
processNode(1520, 690, 140, 54, "자율배상 심사", { size: 20 });
decisionNode(1650, 690, 100, 70, "승인?", { fill: colors.yellow, stroke: colors.yellowStroke, size: 18 });

processNode(1520, 855, 160, 60, ["환급금 결정·통지", "피해액의 30%"], { fill: "#f1ecff", stroke: "#7256a8", size: 19, lineHeight: 23 });

processNode(1770, 570, 120, 54, ["환급금", "지급 통지"], { fill: colors.green, stroke: colors.greenStroke, size: 19, lineHeight: 22 });
processNode(1770, 690, 120, 54, ["배상금", "지급 통지"], { fill: colors.green, stroke: colors.greenStroke, size: 19, lineHeight: 22 });
processNode(1770, 1005, 150, 60, ["고객 계좌 지급", "완료 결과 회신"], { fill: colors.green, stroke: colors.greenStroke, size: 20, lineHeight: 24 });

processNode(1905, 745, 90, 54, ["결과 확인", "절차 종료"], { fill: colors.green, stroke: colors.greenStroke, size: 17, lineHeight: 20 });
processNode(1870, 300, 120, 54, ["지급·결과", "확인"], { fill: colors.green, stroke: colors.greenStroke, size: 19, lineHeight: 22 });
circleNode(1955, 300, 15, true);

svg.push('</svg>');

const output = join(outputDir, "with-won-business-process.svg");
await writeFile(output, svg.join("\n"), "utf8");
console.log('with-won-business-process.svg: ' + width + 'x' + height);
