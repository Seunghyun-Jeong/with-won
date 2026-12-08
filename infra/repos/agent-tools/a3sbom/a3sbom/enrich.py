"""우선순위 재료 — CISA KEV(실제 공격 중), FIRST EPSS(30일 내 공격 확률)"""
from __future__ import annotations

from typing import Iterable, Optional

import requests

KEV_URL = "https://www.cisa.gov/sites/default/files/feeds/known_exploited_vulnerabilities.json"
EPSS_URL = "https://api.first.org/data/v1/epss"


def fetch_kev(session: Optional[requests.Session] = None, timeout: int = 30) -> set[str]:
    s = session or requests.Session()
    r = s.get(KEV_URL, timeout=timeout)
    r.raise_for_status()
    return {v["cveID"] for v in r.json().get("vulnerabilities", [])}


def fetch_epss(cves: Iterable[str], session: Optional[requests.Session] = None, timeout: int = 30) -> dict[str, float]:
    s = session or requests.Session()
    ids = sorted(set(cves))
    out: dict[str, float] = {}
    for i in range(0, len(ids), 100):  # 한 번에 100개씩
        r = s.get(EPSS_URL, params={"cve": ",".join(ids[i:i + 100])}, timeout=timeout)
        r.raise_for_status()
        for row in r.json().get("data", []):
            out[row["cve"]] = float(row["epss"])
    return out
