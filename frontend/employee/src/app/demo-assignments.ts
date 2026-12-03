"use client";

import { demoIncidents, type IncidentView } from "./incident-data";
import { readReviewValue, saveReviewValue, useReviewValue } from "./incidents/review-ui/review-session";

const scope = "incident-list";
const field = "demo-assignments";

export function useDemoAssignedIds() {
  return useReviewValue(scope, field).split(",").filter(Boolean);
}

export function demoRowsForView(view: IncidentView, assignedIds: string[]) {
  const assigned = demoIncidents.unassigned
    .filter(({ id }) => assignedIds.includes(id))
    .map((row) => ({ ...row, assignee: "김다은", status: "IN_REVIEW" }));
  if (view === "mine") return [...demoIncidents.mine, ...assigned];
  if (view === "unassigned") return demoIncidents.unassigned.filter(({ id }) => !assignedIds.includes(id));

  return [
    ...demoIncidents.all.map((row) => assigned.find(({ id }) => id === row.id) ?? row),
    ...assigned.filter(({ id }) => !demoIncidents.all.some((row) => row.id === id)),
  ];
}

export function assignDemoIncident(incidentId: string) {
  if (!demoIncidents.unassigned.some(({ id }) => id === incidentId)) return false;

  const assignedIds = readReviewValue(scope, field).split(",").filter(Boolean);
  if (!assignedIds.includes(incidentId)) saveReviewValue(scope, field, [...assignedIds, incidentId].join(","));
  return true;
}
