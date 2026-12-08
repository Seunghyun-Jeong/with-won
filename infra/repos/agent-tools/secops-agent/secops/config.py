"""설정 — 일반 값은 환경변수(45-platform 이 ConfigMap 으로), 토큰은 Secrets Manager 비밀 하나에서

비밀 (Secrets Manager <prefix>/secops/agent, JSON):
  slack_bot_token   xoxb-...   메시지 보내기·수정 (chat:write)
  slack_app_token   xapp-...   Socket Mode 연결 (connections:write)
  slack_channel_id  C0...      알림 채널
  slack_approvers   U0...      Accept/Reject 를 누를 수 있는 Slack 사용자 ID (쉼표로 여러 명)
  gitlab_token      glpat-...  앱 저장소 MR 생성·머지 (Project access token, api 범위, Developer 이상)
"""
from __future__ import annotations

import json
import os
from dataclasses import dataclass, field
from typing import Optional


def _bool(v: Optional[str], default: bool = False) -> bool:
    if v is None or v == "":
        return default
    return v.strip().lower() in ("1", "true", "yes", "on")


@dataclass
class Config:
    region: str = "ap-northeast-2"
    sbom_bucket: str = ""
    queue_url: str = ""
    state_key: str = "state/secops.json"
    secret_id: str = ""
    gitlab_url: str = ""          # 클러스터 안에서 API 호출 (http://gitlab.a3.internal)
    gitlab_web_url: str = ""      # Slack 링크용 (사람이 여는 주소)
    app_repo: str = "a3/app-repo"
    app_components: dict[str, str] = field(default_factory=dict)  # 자산(이미지) → 저장소 폴더
    inventory_path: str = ""
    scan_interval_minutes: int = 60
    dry_run: bool = True
    llm_main: str = ""
    llm_sub: str = ""
    metrics_port: int = 9108
    grafana_url: str = ""

    slack_bot_token: str = ""
    slack_app_token: str = ""
    slack_channel: str = ""
    approvers: frozenset[str] = frozenset()
    gitlab_token: str = ""

    @property
    def slack_enabled(self) -> bool:
        return bool(self.slack_bot_token and self.slack_channel)

    @property
    def gitlab_enabled(self) -> bool:
        return bool(self.gitlab_url and self.gitlab_token)

    def redacted(self) -> dict:
        """로그용 — 토큰은 있다/없다만"""
        d = {k: v for k, v in self.__dict__.items() if not k.endswith("_token")}
        d["approvers"] = sorted(self.approvers)
        for k in ("slack_bot_token", "slack_app_token", "gitlab_token"):
            d[k] = "set" if getattr(self, k) else "missing"
        return d


def load_config(env=None, secrets_client=None) -> Config:
    env = os.environ if env is None else env
    cfg = Config(
        region=env.get("AWS_REGION", "ap-northeast-2"),
        sbom_bucket=env.get("SBOM_BUCKET", ""),
        queue_url=env.get("SBOM_EVENTS_QUEUE_URL", ""),
        state_key=env.get("STATE_KEY", "state/secops.json"),
        secret_id=env.get("SECRET_ID", ""),
        gitlab_url=env.get("GITLAB_URL", "").rstrip("/"),
        gitlab_web_url=(env.get("GITLAB_WEB_URL") or env.get("GITLAB_URL", "")).rstrip("/"),
        app_repo=env.get("APP_REPO", "a3/app-repo"),
        app_components=json.loads(env.get("APP_COMPONENTS") or "{}"),
        inventory_path=env.get("INVENTORY_PATH", ""),
        scan_interval_minutes=int(env.get("SCAN_INTERVAL_MINUTES", "60")),
        dry_run=_bool(env.get("DRY_RUN"), True),
        llm_main=env.get("LLM_MAIN_MODEL", ""),
        llm_sub=env.get("LLM_SUB_MODEL") or env.get("LLM_MAIN_MODEL", ""),
        metrics_port=int(env.get("METRICS_PORT", "9108")),
        grafana_url=env.get("GRAFANA_DASHBOARD_URL", ""),
    )
    if cfg.secret_id:
        if secrets_client is None:
            import boto3

            secrets_client = boto3.client("secretsmanager", region_name=cfg.region)
        sec = json.loads(secrets_client.get_secret_value(SecretId=cfg.secret_id)["SecretString"])
        cfg.slack_bot_token = sec.get("slack_bot_token", "")
        cfg.slack_app_token = sec.get("slack_app_token", "")
        cfg.slack_channel = sec.get("slack_channel_id", "")
        cfg.approvers = frozenset(u.strip() for u in sec.get("slack_approvers", "").split(",") if u.strip())
        cfg.gitlab_token = sec.get("gitlab_token", "")
    return cfg
