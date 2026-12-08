"""자산 ↔ 취약점 대조 — a3sbom 툴킷 그대로 사용 (S3 앱 SBOM + 플랫폼 자산 목록 → OSV·KEV·EPSS)"""
from __future__ import annotations

import logging
import os

from a3sbom.enrich import fetch_epss, fetch_kev
from a3sbom.osv import OsvClient
from a3sbom.scan import build_findings
from a3sbom.sources import load_inventory, load_sbom_s3

log = logging.getLogger(__name__)


class Scanner:
    def __init__(self, bucket: str, inventory_path: str, s3=None):
        self.bucket, self.inventory_path, self.s3 = bucket, inventory_path, s3

    def scan(self) -> tuple[int, list[dict], set[str]]:
        """(부품 수, Finding dict 목록, 검사한 자산 이름들)"""
        comps, apps = [], {}
        if self.inventory_path and os.path.exists(self.inventory_path):
            plat, apps = load_inventory(self.inventory_path)
            comps += plat
        owners = (apps or {}).get("owners", {})
        exposures = {k: "internet" for k in owners if k.endswith(("-frontend", "-backend"))}
        if self.bucket:
            comps += load_sbom_s3(self.bucket, owners, exposures, s3=self.s3)
        if not comps:
            log.warning("검사할 자산 없음 (SBOM 버킷 비었음 + 자산 목록 없음)")
            return 0, [], set()
        try:
            kev = fetch_kev()
        except Exception as exc:  # KEV 못 받아도 검사는 계속 (우선순위만 덜 정확)
            log.warning("CISA KEV 조회 실패: %s", exc)
            kev = set()

        def _epss(cves):
            try:
                return fetch_epss(cves)
            except Exception as exc:
                log.warning("EPSS 조회 실패: %s", exc)
                return {}

        findings = build_findings(comps, OsvClient(), kev=kev, epss_fetcher=_epss)
        return len(comps), [f.to_dict() for f in findings], {c.asset for c in comps}
