"""Prometheus 지표 — Grafana "A3 보안" 대시보드·알림 규칙(a3-secops)이 이 이름을 쓴다"""
from __future__ import annotations

from prometheus_client import CollectorRegistry, Counter, Gauge, Histogram

REGISTRY = CollectorRegistry()

findings_open = Gauge(
    "a3_secops_findings_open", "열린(미해결) 취약점 수", ["priority", "asset", "asset_kind", "status"], registry=REGISTRY
)
finding_info = Gauge(
    "a3_secops_finding_info", "열린 취약점 1건 = 1 (대시보드 표)",
    ["priority", "cve", "asset", "component", "current", "fixed", "status"], registry=REGISTRY,
)
findings_detected = Counter("a3_secops_findings_detected_total", "새로 발견한 취약점", ["priority"], registry=REGISTRY)
findings_resolved = Counter("a3_secops_findings_resolved_total", "새 SBOM 에서 사라진(해결) 취약점", ["priority"], registry=REGISTRY)
time_to_resolve = Histogram(
    "a3_secops_time_to_resolve_seconds", "발견 → 해결 시간",
    buckets=(3600, 4 * 3600, 12 * 3600, 86400, 3 * 86400, 7 * 86400, 30 * 86400), registry=REGISTRY,
)
runs = Counter("a3_secops_runs_total", "검사 실행", ["trigger", "result"], registry=REGISTRY)
last_run = Gauge("a3_secops_last_run_timestamp_seconds", "마지막 검사 시각", ["trigger", "result"], registry=REGISTRY)
components = Gauge("a3_secops_components", "마지막 검사에서 본 부품 수", registry=REGISTRY)
queue_messages = Gauge("a3_secops_queue_messages", "SBOM 이벤트 큐 대기 메시지", registry=REGISTRY)
decisions = Counter("a3_secops_decisions_total", "Slack 버튼 결정", ["decision"], registry=REGISTRY)
mrs = Counter("a3_secops_mrs_total", "수정 MR", ["result"], registry=REGISTRY)
notifications = Counter("a3_secops_notifications_total", "Slack 전송", ["kind", "result"], registry=REGISTRY)
llm_tokens = Counter("a3_secops_llm_tokens_total", "Bedrock 토큰", ["model", "direction"], registry=REGISTRY)
llm_calls = Counter("a3_secops_llm_calls_total", "Bedrock 호출", ["model", "result"], registry=REGISTRY)

OPEN_STATUSES = ("new", "mr_open", "ready", "ci_failed", "accepted", "guide_only", "needs_manual", "dry_run", "acknowledged", "rejected")


def refresh_open(findings: dict[str, dict]) -> None:
    """상태 저장소 → 게이지 다시 채우기 (사라진 라벨이 남지 않게 비우고 채운다)"""
    findings_open.clear()
    finding_info.clear()
    counts: dict[tuple, int] = {}
    for rec in findings.values():
        if rec.get("status") == "resolved":
            continue
        k = (rec["priority"], rec["asset"], rec.get("asset_kind", ""), rec.get("status", "new"))
        counts[k] = counts.get(k, 0) + 1
        finding_info.labels(
            rec["priority"],
            ",".join(rec.get("cve_ids") or [rec["vuln_id"]]),
            rec["asset"],
            rec["component"],
            rec["current_version"],
            rec.get("fixed_version") or "-",
            rec.get("status", "new"),
        ).set(1)
    for k, n in counts.items():
        findings_open.labels(*k).set(n)
