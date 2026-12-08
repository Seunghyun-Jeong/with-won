"""이미 알린 것 기억 — 새로 생긴 Finding 만 에이전트에 넘긴다 (중복 알림 방지)

상태는 JSON 하나: {"seen": {"<finding key>": "<처음 본 시각>"}, "last_run": "..."}
로컬 파일 또는 S3 (s3://bucket/state/seen.json). 클러스터가 꺼졌다 켜져도 이어서 동작
"""
from __future__ import annotations

import datetime as dt
import json
import pathlib
from typing import Optional

from .models import Finding


def _now() -> str:
    return dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds")


def load_state(path: Optional[str], s3=None) -> dict:
    if not path:
        return {"seen": {}}
    if path.startswith("s3://"):
        bucket, _, key = path[5:].partition("/")
        try:
            return json.loads(s3.get_object(Bucket=bucket, Key=key)["Body"].read())
        except Exception:
            return {"seen": {}}
    p = pathlib.Path(path)
    return json.loads(p.read_text()) if p.exists() else {"seen": {}}


def save_state(path: Optional[str], state: dict, s3=None) -> None:
    if not path:
        return
    body = json.dumps(state, ensure_ascii=False, indent=2)
    if path.startswith("s3://"):
        bucket, _, key = path[5:].partition("/")
        s3.put_object(Bucket=bucket, Key=key, Body=body.encode())
        return
    pathlib.Path(path).write_text(body)


def split_new(findings: list[Finding], state: dict) -> tuple[list[Finding], dict]:
    """(새 Finding 목록, 갱신된 상태). 사라진(고쳐진) 키는 상태에서 지워 다시 생기면 또 알린다"""
    seen = dict(state.get("seen", {}))
    current = {f.key for f in findings}
    new = [f for f in findings if f.key not in seen]
    now = _now()
    for f in new:
        seen[f.key] = now
    seen = {k: v for k, v in seen.items() if k in current}
    return new, {"seen": seen, "last_run": now}
