import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const directory = path.dirname(fileURLToPath(import.meta.url));
const source = fs.readFileSync(path.join(directory, "with-won-erd.mmd"), "utf8");

const entities = new Map();
const relations = [];
const lines = source.split(/\r?\n/);

for (let index = 0; index < lines.length; index += 1) {
  const line = lines[index].trim();
  const entityMatch = line.match(/^(\w+)\["([^"]+)"\]\s*\{$/);
  if (entityMatch) {
    const [, id, label] = entityMatch;
    const attributes = [];
    for (index += 1; index < lines.length && lines[index].trim() !== "}"; index += 1) {
      const attribute = lines[index].trim().match(/^(\S+)\s+(\S+)(?:\s+(.+))?$/);
      if (attribute) attributes.push({ type: attribute[1], name: attribute[2], key: attribute[3] ?? "" });
    }
    entities.set(id, { id, label, attributes });
    continue;
  }

  const relationMatch = line.match(/^(\w+)\s+([|o}{]+(?:--|\.\.)[|o}{]+)\s+(\w+)\s+:\s+([\w_]+)$/);
  if (relationMatch) {
    relations.push({ from: relationMatch[1], cardinality: relationMatch[2], to: relationMatch[3], label: relationMatch[4] });
  }
}

const groups = [
  {
    name: "Identity & Reference",
    color: "#0B6EAF",
    entities: ["customers", "employees", "accounts", "authSessions", "authLoginAttempts", "checkItems"],
  },
  {
    name: "Incident & Transaction",
    color: "#1A7F4B",
    entities: ["incidents", "applications", "transactions", "incidentTransactions", "bankSecurityEvents", "customerSavedDrafts"],
  },
  {
    name: "Review & Payment",
    color: "#7A4EB3",
    entities: [
      "applicationFormVersions", "applicationConsents", "applicationReviews", "compensationCalculations",
      "decisions", "refundResultRecords", "amendmentRequests", "amendmentRequestApplications",
    ],
  },
  {
    name: "Evidence & AI",
    color: "#C06125",
    entities: ["evidenceFiles", "evidenceVersions", "aiJobs", "aiAnalysisVersions", "timelineEvents"],
  },
  {
    name: "Workflow & Audit",
    color: "#A33A5B",
    entities: ["supplementRequests", "supplementResponses", "statusHistory", "notifications", "auditLogs"],
  },
];

const escapeXml = (value) => value
  .replaceAll("&", "&amp;")
  .replaceAll("<", "&lt;")
  .replaceAll(">", "&gt;")
  .replaceAll('"', "&quot;");

const margin = 54;
const titleHeight = 112;
const columnWidth = 350;
const columnGap = 48;
const cardWidth = 330;
const rowHeight = 25;
const cardGap = 26;
const groupTitleHeight = 54;
const positions = new Map();

let maxColumnHeight = 0;
groups.forEach((group, groupIndex) => {
  const x = margin + groupIndex * (columnWidth + columnGap);
  let y = titleHeight + groupTitleHeight;
  for (const entityId of group.entities) {
    const entity = entities.get(entityId);
    if (!entity) throw new Error(`Unknown entity in layout: ${entityId}`);
    const height = 56 + entity.attributes.length * rowHeight + 16;
    positions.set(entityId, { x, y, width: cardWidth, height, color: group.color });
    y += height + cardGap;
  }
  maxColumnHeight = Math.max(maxColumnHeight, y);
});

const width = margin * 2 + groups.length * columnWidth + (groups.length - 1) * columnGap;
const height = maxColumnHeight + 50;

const svg = [];
svg.push(`<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="0 0 ${width} ${height}">`);
svg.push(`<defs>
  <filter id="shadow" x="-10%" y="-10%" width="120%" height="130%"><feDropShadow dx="0" dy="2" stdDeviation="3" flood-color="#10243E" flood-opacity="0.13"/></filter>
  <marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse"><path d="M 0 0 L 10 5 L 0 10 z" fill="#8794A7"/></marker>
  <style>
    text { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Arial, sans-serif; }
    .title { font-size: 30px; font-weight: 750; fill: #172235; }
    .subtitle { font-size: 14px; fill: #667085; }
    .group-title { font-size: 17px; font-weight: 700; }
    .table-title { font-size: 16px; font-weight: 700; fill: #172235; }
    .column { font-size: 12px; fill: #344054; }
    .type { font-size: 11px; fill: #8A94A6; }
    .badge { font-size: 9px; font-weight: 700; fill: #FFFFFF; }
  </style>
</defs>`);
svg.push(`<rect width="100%" height="100%" fill="#F4F7FB"/>`);
svg.push(`<text class="title" x="${margin}" y="48">With-Won Database ERD</text>`);
svg.push(`<text class="subtitle" x="${margin}" y="74">Flyway V1–V13 기준 · 30 tables · PK/FK 및 핵심 컬럼 중심</text>`);
svg.push(`<text class="subtitle" x="${width - margin}" y="48" text-anchor="end">생성일 2026-12-08</text>`);
svg.push(`<text class="subtitle" x="${width - margin}" y="74" text-anchor="end">선은 부모 → 참조 테이블(FK)을 의미합니다</text>`);

groups.forEach((group, index) => {
  const x = margin + index * (columnWidth + columnGap);
  svg.push(`<rect x="${x}" y="${titleHeight}" width="${cardWidth}" height="36" rx="10" fill="${group.color}" opacity="0.11"/>`);
  svg.push(`<circle cx="${x + 17}" cy="${titleHeight + 18}" r="5" fill="${group.color}"/>`);
  svg.push(`<text class="group-title" x="${x + 31}" y="${titleHeight + 24}" fill="${group.color}">${escapeXml(group.name)}</text>`);
});

// Draw relations below the cards so table content remains readable.
relations.forEach((relation, relationIndex) => {
  const from = positions.get(relation.from);
  const to = positions.get(relation.to);
  if (!from || !to) return;

  let x1;
  let y1;
  let x2;
  let y2;
  let pathData;
  const offset = ((relationIndex % 7) - 3) * 3;

  if (relation.from === relation.to || Math.abs(from.x - to.x) < 2) {
    x1 = from.x + from.width;
    y1 = from.y + from.height * 0.42 + offset;
    x2 = to.x + to.width;
    y2 = to.y + to.height * 0.62 + offset;
    const loopX = Math.max(x1, x2) + 20 + (relationIndex % 5) * 5;
    pathData = `M ${x1} ${y1} C ${loopX} ${y1}, ${loopX} ${y2}, ${x2} ${y2}`;
  } else if (from.x < to.x) {
    x1 = from.x + from.width;
    y1 = from.y + from.height / 2 + offset;
    x2 = to.x;
    y2 = to.y + to.height / 2 - offset;
    const middle = (x1 + x2) / 2;
    pathData = `M ${x1} ${y1} C ${middle} ${y1}, ${middle} ${y2}, ${x2} ${y2}`;
  } else {
    x1 = from.x;
    y1 = from.y + from.height / 2 + offset;
    x2 = to.x + to.width;
    y2 = to.y + to.height / 2 - offset;
    const middle = (x1 + x2) / 2;
    pathData = `M ${x1} ${y1} C ${middle} ${y1}, ${middle} ${y2}, ${x2} ${y2}`;
  }

  svg.push(`<path d="${pathData}" fill="none" stroke="#8794A7" stroke-width="1.15" stroke-opacity="0.42" marker-end="url(#arrow)"/>`);
});

for (const [entityId, position] of positions) {
  const entity = entities.get(entityId);
  const { x, y, width: cardW, height: cardH, color } = position;
  svg.push(`<g filter="url(#shadow)">`);
  svg.push(`<rect x="${x}" y="${y}" width="${cardW}" height="${cardH}" rx="11" fill="#FFFFFF" stroke="#D8DEE9"/>`);
  svg.push(`<path d="M ${x + 11} ${y} H ${x + cardW - 11} Q ${x + cardW} ${y} ${x + cardW} ${y + 11} V ${y + 43} H ${x} V ${y + 11} Q ${x} ${y} ${x + 11} ${y}" fill="${color}" opacity="0.12"/>`);
  svg.push(`<rect x="${x}" y="${y}" width="5" height="${cardH}" rx="2.5" fill="${color}"/>`);
  svg.push(`<text class="table-title" x="${x + 17}" y="${y + 28}">${escapeXml(entity.label)}</text>`);
  svg.push(`<line x1="${x + 12}" y1="${y + 44}" x2="${x + cardW - 12}" y2="${y + 44}" stroke="#E6EAF0"/>`);

  entity.attributes.forEach((attribute, attributeIndex) => {
    const rowY = y + 65 + attributeIndex * rowHeight;
    const keys = attribute.key.split(",").map((value) => value.trim()).filter((value) => value === "PK" || value === "FK" || value === "UK");
    let nameX = x + 17;
    for (const key of keys) {
      const badgeWidth = key === "PK" || key === "FK" || key === "UK" ? 24 : 28;
      const badgeColor = key === "PK" ? "#1D4ED8" : key === "FK" ? "#7A4EB3" : "#667085";
      svg.push(`<rect x="${nameX}" y="${rowY - 12}" width="${badgeWidth}" height="16" rx="4" fill="${badgeColor}"/>`);
      svg.push(`<text class="badge" x="${nameX + badgeWidth / 2}" y="${rowY}" text-anchor="middle">${key}</text>`);
      nameX += badgeWidth + 5;
    }
    svg.push(`<text class="column" x="${nameX}" y="${rowY}">${escapeXml(attribute.name)}</text>`);
    svg.push(`<text class="type" x="${x + cardW - 16}" y="${rowY}" text-anchor="end">${escapeXml(attribute.type)}</text>`);
  });
  svg.push(`</g>`);
}

svg.push(`</svg>`);
fs.writeFileSync(path.join(directory, "with-won-erd.svg"), svg.join("\n"));
console.log(`Rendered ${entities.size} entities and ${relations.length} relations to with-won-erd.svg (${width}x${height})`);
