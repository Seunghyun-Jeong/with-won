"""상태 저장 — S3 JSON 하나 (state/secops.json). 클러스터를 매일 지웠다 켜도 이어진다

{
  "findings": { "<finding key>": {...Finding, status, group, first_seen, resolved_at, notified_priority} },
  "groups":   { "<group id>":   {asset, keys, status, mr_iid, mr_url, branch, slack_ts, created_at, decided_by, ...} },
  "last_runs": { "<trigger>": "<시각>" }
}
상태 흐름 (group / finding 공통):
  new → mr_open(CI 진행) → ready(Accept 대기) → accepted(머지) → resolved(새 SBOM 에서 사라짐)
                         → ci_failed            → rejected / needs_manual(반영했는데도 남음)
  guide_only(자동 수정 불가 → 안내) → acknowledged(확인함) → resolved
  dry_run(DRY_RUN=true: 알림만)
"""
from __future__ import annotations

import datetime as dt
import json
import threading
from typing import Optional


def now_iso() -> str:
    return dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds")


def parse_iso(s: Optional[str]) -> Optional[dt.datetime]:
    return dt.datetime.fromisoformat(s) if s else None


class Store:
    def __init__(self, s3=None, bucket: str = "", key: str = "state/secops.json", path: Optional[str] = None):
        self.s3, self.bucket, self.key, self.path = s3, bucket, key, path
        self.lock = threading.RLock()  # 검사 루프 스레드 + Slack 버튼 스레드가 같이 쓴다
        self.data: dict = {"findings": {}, "groups": {}, "last_runs": {}}

    # ---------------------------------------------------------------- 읽기/쓰기
    def load(self) -> "Store":
        raw = None
        if self.path:
            try:
                with open(self.path) as fh:
                    raw = fh.read()
            except FileNotFoundError:
                raw = None
        elif self.s3 is not None:
            try:
                raw = self.s3.get_object(Bucket=self.bucket, Key=self.key)["Body"].read()
            except self.s3.exceptions.NoSuchKey:
                raw = None
        if raw:
            d = json.loads(raw)
            self.data = {"findings": d.get("findings", {}), "groups": d.get("groups", {}), "last_runs": d.get("last_runs", {})}
        return self

    def save(self) -> None:
        with self.lock:
            body = json.dumps(self.data, ensure_ascii=False, indent=1, sort_keys=True)
        if self.path:
            with open(self.path, "w") as fh:
                fh.write(body)
        elif self.s3 is not None:
            self.s3.put_object(Bucket=self.bucket, Key=self.key, Body=body.encode(), ContentType="application/json")

    # ---------------------------------------------------------------- 편의
    @property
    def findings(self) -> dict[str, dict]:
        return self.data["findings"]

    @property
    def groups(self) -> dict[str, dict]:
        return self.data["groups"]

    def group(self, gid: str) -> Optional[dict]:
        return self.groups.get(gid)

    def set_group_status(self, gid: str, status: str, **extra) -> dict:
        with self.lock:
            g = self.groups[gid]
            g["status"] = status
            g["updated_at"] = now_iso()
            g.update(extra)
            for k in g["keys"]:
                f = self.findings.get(k)
                if f and f.get("status") != "resolved" and f.get("group") == gid:
                    f["status"] = status
            return g

    def open_group_for_asset(self, asset: str) -> Optional[str]:
        """아직 결정 안 된(Accept/Reject 전) 같은 자산 그룹 — 새 건이 오면 합쳐서 MR 다시 만든다"""
        for gid, g in self.groups.items():
            if g["asset"] == asset and g["status"] in ("new", "mr_open", "ready", "ci_failed", "dry_run"):
                return gid
        return None
