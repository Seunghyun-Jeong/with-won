"""GitLab API — 앱 저장소에 수정 MR 만들기·상태 보기·머지·닫기 (requests 만 사용)

토큰: Project access token (api 범위, Developer) — 이 저장소 하나에만 권한. Secrets Manager 에서 읽는다
머지는 Slack Accept 를 누른 사람이 승인자 목록에 있을 때만 (slack.py → agent.decide)
"""
from __future__ import annotations

import base64
import urllib.parse
from typing import Optional

import requests


class GitLabError(RuntimeError):
    pass


class GitLab:
    def __init__(self, base_url: str, token: str, project: str, timeout: int = 20, session=None):
        self.api = f"{base_url.rstrip('/')}/api/v4"
        self.project = project
        self.pid = urllib.parse.quote(project, safe="")
        self.timeout = timeout
        self.http = session or requests.Session()
        self.http.headers.update({"PRIVATE-TOKEN": token, "User-Agent": "a3-secops-agent"})

    # ---------------------------------------------------------------- 공통
    def _req(self, method: str, path: str, **kw):
        r = self.http.request(method, f"{self.api}/projects/{self.pid}{path}", timeout=self.timeout, **kw)
        if r.status_code >= 400:
            raise GitLabError(f"{method} {path} → {r.status_code}: {r.text[:300]}")
        return r.json() if r.content and r.headers.get("Content-Type", "").startswith("application/json") else r

    def default_branch(self) -> str:
        r = self.http.get(f"{self.api}/projects/{self.pid}", timeout=self.timeout)
        if r.status_code >= 400:
            raise GitLabError(f"project {self.project} → {r.status_code}: {r.text[:200]}")
        return r.json()["default_branch"]

    # ---------------------------------------------------------------- 파일
    def list_dir(self, path: str, ref: str) -> list[str]:
        items = self._req("GET", "/repository/tree", params={"path": path, "ref": ref, "per_page": 100})
        return [i["name"] for i in items if i.get("type") == "blob"]

    def read_file(self, path: str, ref: str) -> Optional[str]:
        fp = urllib.parse.quote(path, safe="")
        r = self.http.get(f"{self.api}/projects/{self.pid}/repository/files/{fp}", params={"ref": ref}, timeout=self.timeout)
        if r.status_code == 404:
            return None
        if r.status_code >= 400:
            raise GitLabError(f"read {path} → {r.status_code}")
        return base64.b64decode(r.json()["content"]).decode("utf-8")

    # ---------------------------------------------------------------- MR
    def commit_to_new_branch(self, branch: str, base: str, message: str, changes: dict[str, str]) -> str:
        """새 브랜치를 만들면서 파일 여러 개를 한 커밋으로 (start_branch)"""
        body = {
            "branch": branch,
            "start_branch": base,
            "commit_message": message,
            "actions": [{"action": "update", "file_path": p, "content": c} for p, c in changes.items()],
        }
        return self._req("POST", "/repository/commits", json=body)["id"]

    def create_mr(self, source: str, target: str, title: str, description: str, labels: list[str]) -> dict:
        mr = self._req("POST", "/merge_requests", json={
            "source_branch": source,
            "target_branch": target,
            "title": title,
            "description": description,
            "labels": ",".join(labels),
            "remove_source_branch": True,
            "squash": True,
        })
        return {"iid": mr["iid"], "web_url": mr["web_url"]}

    def mr_status(self, iid: int) -> dict:
        """{'state': opened|merged|closed, 'pipeline': success|failed|running|pending|None, 'mergeable': bool, 'sha': ...}"""
        mr = self._req("GET", f"/merge_requests/{iid}")
        pipe = (mr.get("head_pipeline") or {}).get("status")
        detailed = mr.get("detailed_merge_status") or mr.get("merge_status")
        return {
            "state": mr["state"],
            "pipeline": pipe,
            "mergeable": detailed in ("mergeable", "can_be_merged"),
            "merge_detail": detailed,
            "sha": mr.get("sha"),
            "web_url": mr.get("web_url"),
        }

    def merge(self, iid: int, sha: Optional[str] = None) -> dict:
        body = {"should_remove_source_branch": True, "squash": True}
        if sha:
            body["sha"] = sha  # 확인한 그 커밋일 때만 머지 (중간에 누가 푸시하면 실패)
        r = self._req("PUT", f"/merge_requests/{iid}/merge", json=body)
        return {"state": r.get("state"), "merge_commit_sha": r.get("merge_commit_sha")}

    def close(self, iid: int) -> None:
        self._req("PUT", f"/merge_requests/{iid}", json={"state_event": "close"})

    def comment(self, iid: int, body: str) -> None:
        self._req("POST", f"/merge_requests/{iid}/notes", json={"body": body})

    def delete_branch(self, branch: str) -> None:
        b = urllib.parse.quote(branch, safe="")
        try:
            self._req("DELETE", f"/repository/branches/{b}")
        except GitLabError:
            pass
