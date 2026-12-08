"""OSV.dev 조회 — 우리 부품 목록을 한 번에(최대 1000개씩) 물어보고, 걸린 취약점 상세를 가져온다

OSV 는 GitHub Advisory·PyPI·Go·RustSec·Debian·Ubuntu·Alpine 등 여러 출처를 한 형식으로 모은 DB.
피드를 "pull" 하는 방식이라 주기적으로 다시 물어보면 새로 공개된 취약점도 잡힌다.
"""
from __future__ import annotations

from typing import Iterable, Optional

import requests

from .models import Component, Vulnerability

OSV_API = "https://api.osv.dev/v1"
BATCH = 1000


def _cvss_score(vector: str) -> Optional[float]:
    try:
        if vector.startswith("CVSS:4"):
            from cvss import CVSS4

            return float(CVSS4(vector).base_score)
        if vector.startswith("CVSS:3"):
            from cvss import CVSS3

            return float(CVSS3(vector).scores()[0])
    except Exception:  # 형식이 깨진 벡터는 점수 없음으로
        return None
    return None


def parse_vuln(raw: dict) -> Vulnerability:
    best_score, best_vector = None, None
    for sev in raw.get("severity", []) or []:
        vec = sev.get("score", "")
        score = _cvss_score(vec)
        if score is not None and (best_score is None or score > best_score):
            best_score, best_vector = score, vec

    fixed: dict[str, list[str]] = {}
    for aff in raw.get("affected", []) or []:
        pkg = aff.get("package", {})
        key = f"{pkg.get('ecosystem', '')}|{pkg.get('name', '')}"
        for rng in aff.get("ranges", []) or []:
            for ev in rng.get("events", []) or []:
                if "fixed" in ev:
                    fixed.setdefault(key, []).append(ev["fixed"])

    label = (raw.get("database_specific") or {}).get("severity")
    return Vulnerability(
        id=raw["id"],
        aliases=raw.get("aliases", []) or [],
        upstream=raw.get("upstream", []) or [],
        summary=raw.get("summary", "") or "",
        details=(raw.get("details", "") or "")[:4000],
        cvss_score=best_score,
        cvss_vector=best_vector,
        severity_label=label.upper() if isinstance(label, str) else None,
        published=raw.get("published"),
        modified=raw.get("modified"),
        references=[r.get("url") for r in raw.get("references", []) or [] if r.get("url")][:10],
        fixed_versions=fixed,
    )


class OsvClient:
    def __init__(self, session: Optional[requests.Session] = None, base: str = OSV_API, timeout: int = 30):
        self.s = session or requests.Session()
        self.base = base
        self.timeout = timeout
        self._cache: dict[str, Vulnerability] = {}

    def query_batch(self, components: list[Component]) -> dict[int, list[str]]:
        """부품 인덱스 → 걸린 취약점 ID 목록"""
        hits: dict[int, list[str]] = {}
        for start in range(0, len(components), BATCH):
            chunk = components[start:start + BATCH]
            queries = [
                {"package": {"ecosystem": c.ecosystem, "name": c.name}, "version": c.version} for c in chunk
            ]
            pending = {i: q for i, q in enumerate(queries)}
            while pending:  # 결과가 많으면 page_token 으로 이어서
                idxs = list(pending)
                r = self.s.post(f"{self.base}/querybatch", json={"queries": [pending[i] for i in idxs]}, timeout=self.timeout)
                r.raise_for_status()
                nxt = {}
                for i, res in zip(idxs, r.json().get("results", [])):
                    ids = [v["id"] for v in res.get("vulns", []) or []]
                    if ids:
                        hits.setdefault(start + i, []).extend(ids)
                    if res.get("next_page_token"):
                        nxt[i] = {**pending[i], "page_token": res["next_page_token"]}
                pending = nxt
        return hits

    def get(self, vuln_id: str) -> Vulnerability:
        if vuln_id not in self._cache:
            r = self.s.get(f"{self.base}/vulns/{vuln_id}", timeout=self.timeout)
            r.raise_for_status()
            self._cache[vuln_id] = parse_vuln(r.json())
        return self._cache[vuln_id]

    def get_many(self, ids: Iterable[str]) -> dict[str, Vulnerability]:
        return {i: self.get(i) for i in sorted(set(ids))}
