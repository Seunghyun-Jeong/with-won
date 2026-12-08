"""Slack — 알림 메시지(Block Kit)와 버튼 처리 (Socket Mode: 에이전트가 Slack 으로 먼저 연결 → 인그레스 불필요)

메시지 하나 = 자산 하나의 취약점 묶음(group). 상태가 바뀌면 같은 메시지를 고치고, 경과는 스레드 댓글로
버튼
  Accept  : 수정 MR 의 CI 가 통과(ready)했을 때만 보인다 → 누르면 머지 → CI·ArgoCD·Rollouts 카나리로 반영
  Reject  : MR 닫고 보류 (같은 건으로 다시 알리지 않음)
  확인함  : 자동 수정이 안 되는 건(안내만) — 담당자가 봤다는 표시
누를 수 있는 사람: Secrets Manager 의 slack_approvers (나머지는 '권한 없음' 안내만)
"""
from __future__ import annotations

import logging
from typing import Callable, Optional

from . import metrics

log = logging.getLogger(__name__)

PRIO_EMOJI = {"P1": "🔴", "P2": "🟠", "P3": "🟡", "P4": "🔵"}
STATUS_TEXT = {
    "new": "🆕 새로 발견",
    "dry_run": "🧪 알림만 (DRY_RUN — MR 은 만들지 않음)",
    "mr_open": "⏳ 수정 MR 의 CI 확인 중 — 통과하면 Accept 버튼이 생깁니다",
    "ready": "✅ CI 통과 — Accept 를 누르면 머지 → 카나리 배포",
    "ci_failed": "❌ 수정 MR 의 CI 실패 — 버전만 올려서는 안 됨. 아래 조치 안내 참고",
    "accepted": "🚀 승인됨 — CI 빌드 → ArgoCD → 카나리 배포 진행. 새 SBOM 으로 해결 확인 예정",
    "rejected": "⏸ 보류 (Reject) — MR 닫음",
    "guide_only": "🛠 자동 수정 불가 — 아래 조치 안내대로 수동 조치",
    "acknowledged": "👀 확인함 — 수동 조치 진행 중",
    "needs_manual": "⚠️ 반영했지만 새 SBOM 에 아직 남아 있음 — 수동 조치 필요",
    "resolved": "🎉 해결 확인 (새 SBOM 에서 사라짐)",
    "superseded": "↪️ 새로 발견된 건과 합쳐서 다시 알림",
    "baseline": "📋 기준선 — 기록만 (우선순위가 오르면 알림)",
}
ACTION_ACCEPT, ACTION_REJECT, ACTION_ACK = "secops_accept", "secops_reject", "secops_ack"


def _cve_links(f: dict) -> str:
    ids = f.get("cve_ids") or [f["vuln_id"]]
    out = []
    for i in ids[:3]:
        url = f"https://nvd.nist.gov/vuln/detail/{i}" if i.startswith("CVE-") else f"https://osv.dev/vulnerability/{i}"
        out.append(f"<{url}|{i}>")
    return ", ".join(out)


def group_blocks(group: dict, findings: list[dict], *, grafana_url: str = "") -> list[dict]:
    status = group["status"]
    prio = min((f["priority"] for f in findings), default="P4")
    title = f"{PRIO_EMOJI.get(prio, '')} [{prio}] {group['asset']} 취약점 {len(findings)}건"
    blocks: list[dict] = [
        {"type": "header", "text": {"type": "plain_text", "text": title[:150]}},
        {"type": "context", "elements": [{"type": "mrkdwn", "text": STATUS_TEXT.get(status, status)}]},
    ]
    if group.get("escalated"):
        blocks.append({"type": "context", "elements": [{"type": "mrkdwn", "text": "⬆️ 우선순위 상승으로 다시 알림 (KEV 등재·EPSS 상승 등)"}]})

    for f in findings[:8]:
        t = f.get("triage") or {}
        reasons = " · ".join(f.get("priority_reasons") or [])
        fixed = f.get("fixed_version") or "수정 버전 없음"
        how = "자동 수정" if f.get("fix_mode") == "auto" else f"수동 ({f.get('skip_reason') or '자동 수정 대상 아님'})"
        text = (
            f"*{PRIO_EMOJI.get(f['priority'], '')} {t.get('title') or f['component']}*\n"
            f"{_cve_links(f)} · `{f['component']}` `{f['current_version']}` → `{fixed}`\n"
            f"{t.get('risk', '')}\n"
            f"_조치: {t.get('action', '')}_  ({how})"
        )
        if reasons:
            text += f"\n_우선순위 근거: {reasons}_"
        blocks.append({"type": "section", "text": {"type": "mrkdwn", "text": text[:2900]}})
    if len(findings) > 8:
        blocks.append({"type": "context", "elements": [{"type": "mrkdwn", "text": f"외 {len(findings) - 8}건 — Grafana 'A3 보안' 표 참고"}]})

    guide = group.get("guide")
    if guide and guide.get("steps"):
        steps = "\n".join(f"{i + 1}. {s}" for i, s in enumerate(guide["steps"][:6]))
        extra = ""
        if guide.get("verify"):
            extra += f"\n*확인:* {guide['verify']}"
        if guide.get("rollback"):
            extra += f"\n*되돌리기:* {guide['rollback']}"
        if guide.get("caution"):
            extra += f"\n*주의:* {guide['caution']}"
        blocks += [{"type": "divider"}, {"type": "section", "text": {"type": "mrkdwn", "text": f"*조치 안내*\n{steps}{extra}"[:2900]}}]

    links = []
    if group.get("mr_url"):
        links.append(f"<{group['mr_url']}|수정 MR !{group.get('mr_iid')}>")
    if grafana_url:
        links.append(f"<{grafana_url}|대시보드>")
    if group.get("decided_by"):
        links.append(f"결정: <@{group['decided_by']}>")
    if links:
        blocks.append({"type": "context", "elements": [{"type": "mrkdwn", "text": " · ".join(links)}]})

    gid = group["id"]
    buttons = []
    if status == "ready":
        buttons.append({
            "type": "button", "action_id": ACTION_ACCEPT, "value": gid, "style": "primary",
            "text": {"type": "plain_text", "text": "Accept (머지·배포)"},
            "confirm": {
                "title": {"type": "plain_text", "text": "반영할까요?"},
                "text": {"type": "mrkdwn", "text": "MR 을 머지하면 CI 빌드 → ArgoCD → 카나리 배포가 시작됩니다. 에러가 늘면 자동 롤백됩니다."},
                "confirm": {"type": "plain_text", "text": "머지"},
                "deny": {"type": "plain_text", "text": "취소"},
            },
        })
    if status in ("mr_open", "ready", "ci_failed"):
        buttons.append({"type": "button", "action_id": ACTION_REJECT, "value": gid, "style": "danger",
                        "text": {"type": "plain_text", "text": "Reject (보류)"}})
    if status in ("guide_only", "needs_manual", "dry_run"):
        buttons.append({"type": "button", "action_id": ACTION_ACK, "value": gid,
                        "text": {"type": "plain_text", "text": "확인함"}})
    if buttons:
        blocks.append({"type": "actions", "block_id": f"secops_{gid}", "elements": buttons})
    return blocks


def fallback_text(group: dict, findings: list[dict]) -> str:
    prio = min((f["priority"] for f in findings), default="P4")
    return f"[{prio}] {group['asset']} 취약점 {len(findings)}건 — {STATUS_TEXT.get(group['status'], group['status'])}"


class Notifier:
    """메시지 보내기·고치기·스레드 댓글. Slack 이 없으면(토큰 미설정) 로그만"""

    def __init__(self, client=None, channel: str = "", grafana_url: str = ""):
        self.client, self.channel, self.grafana_url = client, channel, grafana_url

    @property
    def enabled(self) -> bool:
        return self.client is not None and bool(self.channel)

    def post_group(self, group: dict, findings: list[dict]) -> Optional[str]:
        if not self.enabled:
            log.info("[slack off] %s", fallback_text(group, findings))
            return None
        try:
            r = self.client.chat_postMessage(channel=self.channel, text=fallback_text(group, findings), unfurl_links=False, unfurl_media=False,
                                             blocks=group_blocks(group, findings, grafana_url=self.grafana_url))
            metrics.notifications.labels("post", "ok").inc()
            return r["ts"]
        except Exception as exc:
            metrics.notifications.labels("post", "error").inc()
            log.error("Slack 전송 실패: %s", exc)
            return None

    def post_text(self, text: str) -> None:
        if not self.enabled:
            log.info("[slack off] %s", text)
            return
        try:
            self.client.chat_postMessage(channel=self.channel, text=text, unfurl_links=False, unfurl_media=False)
            metrics.notifications.labels("post", "ok").inc()
        except Exception as exc:
            metrics.notifications.labels("post", "error").inc()
            log.error("Slack 전송 실패: %s", exc)

    def update_group(self, group: dict, findings: list[dict]) -> None:
        if not self.enabled or not group.get("slack_ts"):
            return
        try:
            self.client.chat_update(channel=self.channel, ts=group["slack_ts"], text=fallback_text(group, findings),
                                    blocks=group_blocks(group, findings, grafana_url=self.grafana_url))
            metrics.notifications.labels("update", "ok").inc()
        except Exception as exc:
            metrics.notifications.labels("update", "error").inc()
            log.error("Slack 수정 실패: %s", exc)

    def reply(self, group: dict, text: str) -> None:
        if not self.enabled:
            log.info("[slack off] %s: %s", group.get("asset"), text)
            return
        try:
            self.client.chat_postMessage(channel=self.channel, thread_ts=group.get("slack_ts"), text=text, unfurl_links=False, unfurl_media=False)
            metrics.notifications.labels("reply", "ok").inc()
        except Exception as exc:
            metrics.notifications.labels("reply", "error").inc()
            log.error("Slack 댓글 실패: %s", exc)


def build_bolt_app(bot_token: str, on_decision: Callable[[str, str, str], tuple[bool, str]]):
    """버튼 처리기. on_decision(group_id, user_id, decision) → (성공?, 사용자에게 보여줄 문구)"""
    from slack_bolt import App

    app = App(token=bot_token)

    def _handle(decision: str):
        def handler(ack, body, client):
            ack()  # 3초 안에 응답해야 Slack 이 '실패'로 안 띄운다 → 실제 처리는 그 다음
            user = body["user"]["id"]
            gid = body["actions"][0]["value"]
            ok, msg = on_decision(gid, user, decision)
            client.chat_postEphemeral(channel=body["channel"]["id"], user=user, text=msg)

        return handler

    app.action(ACTION_ACCEPT)(_handle("accept"))
    app.action(ACTION_REJECT)(_handle("reject"))
    app.action(ACTION_ACK)(_handle("ack"))
    return app
