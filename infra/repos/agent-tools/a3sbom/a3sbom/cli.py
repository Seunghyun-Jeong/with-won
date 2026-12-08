"""명령줄 실행 (에이전트 붙이기 전 단독 테스트용)

  # 로컬 폴더의 SBOM + 자산 목록
  python -m a3sbom scan --sbom-dir ./sboms --inventory platform-assets.json --out findings.json

  # 클러스터 안 (S3 SBOM + ConfigMap 자산 목록 + S3 상태)
  python -m a3sbom scan --s3-bucket a3-dev-sbom-<계정> --inventory /etc/a3/platform-assets.json \\
      --state s3://a3-dev-sbom-<계정>/state/seen.json --only-new --out /tmp/findings.json
"""
from __future__ import annotations

import argparse
import json
import sys

from .enrich import fetch_epss, fetch_kev
from .osv import OsvClient
from .scan import build_findings
from .sources import load_inventory, load_sbom_dir, load_sbom_s3
from .state import load_state, save_state, split_new


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(prog="a3sbom")
    sub = ap.add_subparsers(dest="cmd", required=True)
    sc = sub.add_parser("scan", help="자산 ↔ 취약점 대조")
    sc.add_argument("--sbom-dir")
    sc.add_argument("--s3-bucket")
    sc.add_argument("--inventory", help="platform-assets.json (45-platform ConfigMap a3-asset-inventory)")
    sc.add_argument("--state", help="이미 알린 목록 (파일 또는 s3://bucket/key)")
    sc.add_argument("--only-new", action="store_true", help="상태에 없는 새 Finding 만 출력")
    sc.add_argument("--no-kev", action="store_true")
    sc.add_argument("--no-epss", action="store_true")
    sc.add_argument("--out", default="-")
    a = ap.parse_args(argv)

    components, apps = [], {}
    if a.inventory:
        plat, apps = load_inventory(a.inventory)
        components += plat
    owners = (apps or {}).get("owners", {})
    exposures = {k: "internet" for k in owners if k.endswith("-frontend") or k.endswith("-backend")}
    s3 = None
    if a.sbom_dir:
        components += load_sbom_dir(a.sbom_dir, owners, exposures)
    if a.s3_bucket or (a.state or "").startswith("s3://"):
        import boto3

        s3 = boto3.client("s3")
    if a.s3_bucket:
        components += load_sbom_s3(a.s3_bucket, owners, exposures, s3=s3)
    if not components:
        print("자산이 없음: --sbom-dir / --s3-bucket / --inventory 중 하나 이상", file=sys.stderr)
        return 2

    kev = set() if a.no_kev else fetch_kev()
    findings = build_findings(components, OsvClient(), kev=kev, epss_fetcher=None if a.no_epss else fetch_epss)

    out = findings
    if a.state:
        new, state = split_new(findings, load_state(a.state, s3))
        save_state(a.state, state, s3)
        if a.only_new:
            out = new

    payload = {
        "assets": sorted({c.asset for c in components}),
        "components": len(components),
        "osv_queryable": sum(1 for c in components if c.ecosystem),
        "cpe_only": sorted({c.asset for c in components if not c.ecosystem}),  # NVD 대조는 다음 단계
        "findings": [f.to_dict() for f in out],
    }
    text = json.dumps(payload, ensure_ascii=False, indent=2)
    if a.out == "-":
        print(text)
    else:
        with open(a.out, "w") as fh:
            fh.write(text)
    by = {}
    for f in out:
        by[f.priority] = by.get(f.priority, 0) + 1
    print(f"[a3sbom] 자산 {len(payload['assets'])} · 부품 {len(components)} · 결과 {len(out)} {by}", file=sys.stderr)
    return 0
