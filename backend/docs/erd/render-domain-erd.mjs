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
  if (relationMatch) relations.push({ from: relationMatch[1], cardinality: relationMatch[2], to: relationMatch[3], label: relationMatch[4] });
}

const diagrams = [
  {
    file: "00-major-tables",
    title: "With-Won Major Tables ERD",
    subtitle: "사건 접수·AI 분석부터 심사·환급·자율배상까지의 핵심 데이터 모델",
    slideRatio: true,
    nodes: {
      accounts: [0, 0], transactions: [1, 0], incidentTransactions: [2, 0], timelineEvents: [4, 0],
      customers: [0, 1], incidents: [1, 1], applications: [2, 1], applicationReviews: [3, 1], decisions: [4, 1],
      evidenceFiles: [1, 2], evidenceVersions: [2, 2], aiJobs: [3, 2], aiAnalysisVersions: [4, 2],
    },
  },
  {
    file: "01-core-auth",
    title: "Core Case & Authentication",
    subtitle: "고객·직원·사건·신청 및 인증 구조",
    nodes: {
      customers: [0, 0], incidents: [1, 0], applications: [2, 0], customerSavedDrafts: [3, 0],
      accounts: [1, 2], employees: [0, 3], authSessions: [1, 4], authLoginAttempts: [0, 5], checkItems: [2, 5],
    },
  },
  {
    file: "02-transaction",
    title: "Transaction & Damage Review",
    subtitle: "계좌 거래·피해 거래 확정 및 보안 이벤트",
    nodes: {
      customers: [0, 0], accounts: [1, 0], transactions: [2, 0], bankSecurityEvents: [3, 0],
      employees: [0, 2], incidents: [1, 2], incidentTransactions: [2, 2], customerSavedDrafts: [2, 4],
    },
  },
  {
    file: "03-review-payment",
    title: "Review, Decision & Payment",
    subtitle: "신청서 심사·결정·환급·자율배상 구조",
    nodes: {
      incidents: [0, 0], applications: [1, 0], applicationFormVersions: [2, 0], applicationConsents: [3, 0],
      employees: [0, 2], compensationCalculations: [2, 2], decisions: [3, 2], accounts: [4, 2],
      refundResultRecords: [1, 4], applicationReviews: [3, 4], amendmentRequests: [2, 6], amendmentRequestApplications: [3, 6],
    },
  },
  {
    file: "04-evidence-ai",
    title: "Evidence, AI & Timeline",
    subtitle: "증빙 버전·AI 분석·사건 타임라인 구조",
    nodes: {
      customers: [0, 0], employees: [0, 2], incidents: [1, 1], evidenceFiles: [2, 0], evidenceVersions: [3, 0],
      aiJobs: [2, 2], aiAnalysisVersions: [3, 2], timelineEvents: [4, 2], transactions: [1, 4], bankSecurityEvents: [2, 4],
    },
  },
  {
    file: "05-workflow-audit",
    title: "Workflow, Notification & Audit",
    subtitle: "보완 요청·상태 이력·알림·감사 로그 구조",
    nodes: {
      customers: [0, 0], incidents: [1, 1], applications: [2, 0], statusHistory: [3, 0],
      employees: [0, 3], supplementRequests: [2, 3], supplementResponses: [3, 3],
      notifications: [3, 5], auditLogs: [2, 6],
    },
  },
];

const escapeXml = (value) => value
  .replaceAll("&", "&amp;")
  .replaceAll("<", "&lt;")
  .replaceAll(">", "&gt;")
  .replaceAll('"', "&quot;");

const cardWidth = 300;
const rowHeight = 25;
const cellWidth = 390;
const cellHeight = 330;
const margin = 60;
const titleHeight = 120;

function cardinalityParts(cardinality) {
  const [left, right] = cardinality.includes("--") ? cardinality.split("--") : cardinality.split("..");
  return { left, right };
}

function marker(svg, x, y, direction, symbol, color) {
  const sign = direction === "right" ? 1 : -1;
  const gap = 7;
  const length = 8;
  if (symbol.includes("{")) {
    svg.push(`<path d="M ${x} ${y} L ${x + sign * length} ${y - 8} M ${x} ${y} L ${x + sign * length} ${y} M ${x} ${y} L ${x + sign * length} ${y + 8}" stroke="${color}" stroke-width="1.7" fill="none"/>`);
    if (symbol.includes("o")) svg.push(`<circle cx="${x + sign * (length + gap)}" cy="${y}" r="4" fill="#FFFFFF" stroke="${color}" stroke-width="1.6"/>`);
  } else {
    svg.push(`<line x1="${x}" y1="${y - 8}" x2="${x}" y2="${y + 8}" stroke="${color}" stroke-width="1.7"/>`);
    if (symbol.includes("||")) svg.push(`<line x1="${x + sign * gap}" y1="${y - 8}" x2="${x + sign * gap}" y2="${y + 8}" stroke="${color}" stroke-width="1.7"/>`);
    if (symbol.includes("o")) svg.push(`<circle cx="${x + sign * gap}" cy="${y}" r="4" fill="#FFFFFF" stroke="${color}" stroke-width="1.6"/>`);
  }
}

function renderDiagram(diagram) {
  const ids = Object.keys(diagram.nodes);
  const positions = new Map();
  let maxColumn = 0;
  let maxRow = 0;

  for (const [id, [column, row]] of Object.entries(diagram.nodes)) {
    const entity = entities.get(id);
    if (!entity) throw new Error(`Unknown entity: ${id}`);
    const height = 52 + entity.attributes.length * rowHeight + 16;
    positions.set(id, {
      x: margin + column * cellWidth,
      y: titleHeight + row * cellHeight,
      width: cardWidth,
      height,
    });
    maxColumn = Math.max(maxColumn, column);
    maxRow = Math.max(maxRow, row);
  }

  const width = margin * 2 + maxColumn * cellWidth + cardWidth;
  const lowestCard = Math.max(...[...positions.values()].map((position) => position.y + position.height));
  const naturalHeight = Math.max(titleHeight + (maxRow + 1) * cellHeight, lowestCard + margin);
  const height = diagram.slideRatio
    ? Math.max(Math.ceil(width * 9 / 16), lowestCard + 35)
    : naturalHeight;
  const svg = [];
  svg.push(`<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="0 0 ${width} ${height}">`);
  svg.push(`<defs>
    <pattern id="grid" width="36" height="36" patternUnits="userSpaceOnUse"><path d="M 36 0 L 0 0 0 36" fill="none" stroke="#DFE5EA" stroke-width="1"/></pattern>
    <filter id="shadow" x="-10%" y="-10%" width="120%" height="130%"><feDropShadow dx="0" dy="2" stdDeviation="2.5" flood-color="#1F3349" flood-opacity="0.18"/></filter>
    <style>
      text { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Arial, sans-serif; }
      .title { font-size: 29px; font-weight: 760; fill: #172235; }
      .subtitle { font-size: 14px; fill: #667085; }
      .table-title { font-size: 16px; font-weight: 750; fill: #16324A; }
      .column { font-size: 12px; fill: #27364A; }
      .type { font-size: 11px; fill: #7A8798; }
      .relation-label { font-size: 10px; fill: #526273; font-weight: 600; }
    </style>
  </defs>`);
  svg.push(`<rect width="100%" height="100%" fill="#FAFBFC"/>`);
  svg.push(`<rect width="100%" height="100%" fill="url(#grid)"/>`);
  svg.push(`<rect x="24" y="22" width="${width - 48}" height="72" fill="#FFFFFF" stroke="#172235" stroke-width="3"/>`);
  svg.push(`<text class="title" x="${width / 2}" y="55" text-anchor="middle">${escapeXml(diagram.title)}</text>`);
  svg.push(`<text class="subtitle" x="${width / 2}" y="78" text-anchor="middle">${escapeXml(diagram.subtitle)} · Flyway V1–V13</text>`);

  const localRelations = relations.filter((relation) => positions.has(relation.from) && positions.has(relation.to)
    && (!diagram.slideRatio || relation.from !== relation.to));

  if (diagram.slideRatio) {
    const portGroups = new Map();
    localRelations.forEach((relation) => {
      const fromColumn = diagram.nodes[relation.from][0];
      const toColumn = diagram.nodes[relation.to][0];
      const side = toColumn >= fromColumn ? "right" : "left";
      const key = `${relation.from}:${side}`;
      portGroups.set(key, [...(portGroups.get(key) ?? []), relation]);
    });

    const defaultFkFields = {
      customers: "customer_id",
      accounts: "account_id",
      incidents: "incident_id",
      applications: "application_id",
      transactions: "transaction_id",
      applicationFormVersions: "form_version_id",
      evidenceFiles: "evidence_file_id",
      compensationCalculations: "calculation_id",
      decisions: "decision_id",
      aiJobs: "ai_job_id",
      aiAnalysisVersions: "analysis_version_id",
    };
    const specialFkFields = {
      "accounts:decisions": "payout_account_id",
      "decisions:transactions": "decision_id",
      "transactions:incidentTransactions": "transaction_id",
      "incidents:incidentTransactions": "incident_id",
      "incidents:refundResultRecords": "incident_id",
      "applicationFormVersions:applicationReviews": "form_version_id",
      "compensationCalculations:decisions": "calculation_id",
    };

    const crowCardinality = (cardX, y, outward, symbol) => {
      const color = "#526273";
      const near = cardX + outward * 5;
      if (symbol.includes("{")) {
        const vertex = near + outward * 13;
        svg.push(`<path d="M ${vertex} ${y} L ${near} ${y - 8} M ${vertex} ${y} L ${near} ${y} M ${vertex} ${y} L ${near} ${y + 8}" fill="none" stroke="${color}" stroke-width="1.7" stroke-linecap="round"/>`);
        if (symbol.includes("o")) {
          svg.push(`<circle cx="${vertex + outward * 8}" cy="${y}" r="4.2" fill="#FFFFFF" stroke="${color}" stroke-width="1.6"/>`);
        } else {
          const barX = vertex + outward * 7;
          svg.push(`<line x1="${barX}" y1="${y - 8}" x2="${barX}" y2="${y + 8}" stroke="${color}" stroke-width="1.7"/>`);
        }
      } else if (symbol.includes("o")) {
        svg.push(`<line x1="${near}" y1="${y - 8}" x2="${near}" y2="${y + 8}" stroke="${color}" stroke-width="1.7"/>`);
        svg.push(`<circle cx="${near + outward * 10}" cy="${y}" r="4.2" fill="#FFFFFF" stroke="${color}" stroke-width="1.6"/>`);
      } else {
        svg.push(`<line x1="${near}" y1="${y - 8}" x2="${near}" y2="${y + 8}" stroke="${color}" stroke-width="1.7"/>`);
        svg.push(`<line x1="${near + outward * 7}" y1="${y - 8}" x2="${near + outward * 7}" y2="${y + 8}" stroke="${color}" stroke-width="1.7"/>`);
      }
    };

    localRelations.forEach((relation, relationIndex) => {
      const from = positions.get(relation.from);
      const to = positions.get(relation.to);
      const [fromColumn, fromRow] = diagram.nodes[relation.from];
      const [toColumn, toRow] = diagram.nodes[relation.to];
      const direction = toColumn >= fromColumn ? 1 : -1;
      const fromSide = direction > 0 ? "right" : "left";
      const portGroup = portGroups.get(`${relation.from}:${fromSide}`);
      const portIndex = portGroup.indexOf(relation);
      const portRange = Math.max(32, from.height - 82);
      const y1 = from.y + 50 + (portIndex + 1) * portRange / (portGroup.length + 1);
      const x1 = direction > 0 ? from.x + from.width : from.x;
      let x2 = direction > 0 ? to.x : to.x + to.width;

      const relationKey = `${relation.from}:${relation.to}`;
      const fkField = specialFkFields[relationKey] ?? defaultFkFields[relation.from];
      const targetEntity = entities.get(relation.to);
      const fkIndex = targetEntity.attributes.findIndex((attribute) => attribute.name === fkField);
      const y2 = fkIndex >= 0 ? to.y + 62 + fkIndex * rowHeight - 3 : to.y + to.height / 2;
      const sourceLaneX = x1 + direction * (18 + (relationIndex % 3) * 5);
      const targetLaneX = x2 - direction * (18 + ((relationIndex + 1) % 3) * 5);
      let pathData;

      if (fromColumn === toColumn) {
        const loopX = from.x + from.width + 28 + (relationIndex % 4) * 9;
        x2 = to.x + to.width;
        pathData = `M ${from.x + from.width} ${y1} H ${loopX} V ${y2} H ${to.x + to.width}`;
      } else if (fromRow === toRow && Math.abs(fromColumn - toColumn) === 1) {
        const middleX = (x1 + x2) / 2 + ((relationIndex % 3) - 1) * 5;
        pathData = `M ${x1} ${y1} H ${middleX} V ${y2} H ${x2}`;
      } else {
        const corridorRow = Math.min(fromRow, toRow);
        const corridorY = fromRow === toRow
          ? from.y - 14 - (relationIndex % 4) * 5
          : titleHeight + (corridorRow + 1) * cellHeight - 13 - (relationIndex % 4) * 5;
        pathData = `M ${x1} ${y1} H ${sourceLaneX} V ${corridorY} H ${targetLaneX} V ${y2} H ${x2}`;
      }

      svg.push(`<path d="${pathData}" fill="none" stroke="#FFFFFF" stroke-width="5.5" stroke-linejoin="round"/>`);
      svg.push(`<path d="${pathData}" fill="none" stroke="#526273" stroke-width="1.45" stroke-linejoin="round"/>`);
      const { left, right } = cardinalityParts(relation.cardinality);
      const sourceOutward = fromColumn === toColumn ? 1 : direction;
      const targetOutward = fromColumn === toColumn ? 1 : -direction;
      crowCardinality(fromColumn === toColumn ? from.x + from.width : x1, y1, sourceOutward, left);
      crowCardinality(x2, y2, targetOutward, right);
    });
  } else localRelations.forEach((relation, relationIndex) => {
    const from = positions.get(relation.from);
    const to = positions.get(relation.to);
    const color = "#526273";
    let x1;
    let y1;
    let x2;
    let y2;
    let midX;
    let pathData;
    const laneOffset = ((relationIndex % 5) - 2) * 7;

    if (relation.from === relation.to || Math.abs(from.x - to.x) < 2) {
      x1 = from.x + from.width;
      y1 = from.y + from.height * 0.42;
      x2 = to.x + to.width;
      y2 = to.y + to.height * 0.62;
      midX = x1 + 26 + (relationIndex % 4) * 9;
      pathData = `M ${x1} ${y1} H ${midX} V ${y2} H ${x2}`;
    } else if (from.x < to.x) {
      x1 = from.x + from.width;
      y1 = from.y + from.height / 2 + laneOffset;
      x2 = to.x;
      y2 = to.y + to.height / 2 - laneOffset;
      midX = (x1 + x2) / 2 + laneOffset;
      pathData = `M ${x1} ${y1} H ${midX} V ${y2} H ${x2}`;
    } else {
      x1 = from.x;
      y1 = from.y + from.height / 2 + laneOffset;
      x2 = to.x + to.width;
      y2 = to.y + to.height / 2 - laneOffset;
      midX = (x1 + x2) / 2 + laneOffset;
      pathData = `M ${x1} ${y1} H ${midX} V ${y2} H ${x2}`;
    }

    svg.push(`<path d="${pathData}" fill="none" stroke="#FFFFFF" stroke-width="5" stroke-linejoin="round"/>`);
    svg.push(`<path d="${pathData}" fill="none" stroke="${color}" stroke-width="1.55" stroke-linejoin="round"/>`);
    const labelY = (y1 + y2) / 2 - 6;
    svg.push(`<rect x="${midX - 43}" y="${labelY - 11}" width="86" height="16" rx="4" fill="#FAFBFC" fill-opacity="0.94"/>`);
    svg.push(`<text class="relation-label" x="${midX}" y="${labelY}" text-anchor="middle">${escapeXml(relation.label)}</text>`);

    const { left, right } = cardinalityParts(relation.cardinality);
    marker(svg, x1 + (from.x < to.x ? 10 : -10), y1, from.x < to.x ? "right" : "left", left, color);
    marker(svg, x2 + (from.x < to.x ? -10 : 10), y2, from.x < to.x ? "left" : "right", right, color);
  });

  for (const id of ids) {
    const entity = entities.get(id);
    const { x, y, width: boxWidth, height: boxHeight } = positions.get(id);
    svg.push(`<g filter="url(#shadow)">`);
    svg.push(`<rect x="${x}" y="${y}" width="${boxWidth}" height="${boxHeight}" rx="5" fill="#FFFFFF" stroke="#8294A5" stroke-width="1.5"/>`);
    svg.push(`<path d="M ${x + 5} ${y} H ${x + boxWidth - 5} Q ${x + boxWidth} ${y} ${x + boxWidth} ${y + 5} V ${y + 42} H ${x} V ${y + 5} Q ${x} ${y} ${x + 5} ${y}" fill="#92BED8"/>`);
    svg.push(`<rect x="${x + 12}" y="${y + 11}" width="18" height="19" rx="2" fill="#EAF3FA" stroke="#4F86B2"/>`);
    svg.push(`<line x1="${x + 17}" y1="${y + 11}" x2="${x + 17}" y2="${y + 30}" stroke="#82A9C7"/><line x1="${x + 24}" y1="${y + 11}" x2="${x + 24}" y2="${y + 30}" stroke="#82A9C7"/>`);
    svg.push(`<text class="table-title" x="${x + 39}" y="${y + 27}">${escapeXml(entity.label)}</text>`);

    entity.attributes.forEach((attribute, attributeIndex) => {
      const rowY = y + 62 + attributeIndex * rowHeight;
      const isPk = /(^|,\s*)PK(,|$)/.test(attribute.key);
      const isFk = /(^|,\s*)FK(,|$)/.test(attribute.key);
      const isUk = /(^|,\s*)UK(,|$)/.test(attribute.key);
      const iconColor = isPk ? "#F2B705" : isFk ? "#D05252" : isUk ? "#7B61A8" : "#3CB7C5";
      if (isPk || isFk) {
        svg.push(`<circle cx="${x + 18}" cy="${rowY - 3}" r="5" fill="${iconColor}"/>`);
        svg.push(`<rect x="${x + 17}" y="${rowY + 1}" width="2" height="6" fill="${iconColor}"/>`);
      } else {
        svg.push(`<rect x="${x + 14}" y="${rowY - 7}" width="9" height="9" rx="2" transform="rotate(45 ${x + 18.5} ${rowY - 2.5})" fill="${iconColor}" opacity="0.8"/>`);
      }
      svg.push(`<text class="column" x="${x + 31}" y="${rowY}">${escapeXml(attribute.name)}</text>`);
      svg.push(`<text class="type" x="${x + boxWidth - 14}" y="${rowY}" text-anchor="end">${escapeXml(attribute.type.toUpperCase())}</text>`);
    });
    svg.push(`<rect x="${x}" y="${y + boxHeight - 22}" width="${boxWidth}" height="22" rx="4" fill="#D7DDE3"/>`);
    svg.push(`<text x="${x + 14}" y="${y + boxHeight - 7}" font-family="Arial" font-size="10" fill="#718096">Indexes</text>`);
    svg.push(`</g>`);
  }

  svg.push(`<text class="subtitle" x="${margin}" y="${height - 22}">노란 키 PK · 빨간 키 FK · 보라색 UK · 직각선은 실제 외래 키 관계</text>`);
  svg.push(`</svg>`);
  fs.writeFileSync(path.join(directory, `${diagram.file}.svg`), svg.join("\n"));
  console.log(`${diagram.file}: ${ids.length} tables, ${localRelations.length} relations, ${width}x${height}`);
}

diagrams.forEach(renderDiagram);
