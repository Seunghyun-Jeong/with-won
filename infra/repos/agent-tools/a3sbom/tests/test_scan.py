"""OSV 를 흉내 내는 가짜 세션으로 전체 흐름 검증 (네트워크 없이)"""
import json
import pathlib

from a3sbom.osv import OsvClient
from a3sbom.scan import build_findings
from a3sbom.sources import load_cyclonedx, load_inventory
from a3sbom.state import split_new

FX = pathlib.Path(__file__).parent / "fixtures"

VULNS = {
    "GHSA-spring-1": {
        "id": "GHSA-spring-1", "aliases": ["CVE-2026-1001"], "summary": "Spring path traversal",
        "severity": [{"type": "CVSS_V3", "score": "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"}],
        "affected": [{"package": {"ecosystem": "Maven", "name": "org.springframework:spring-core"},
                      "ranges": [{"type": "ECOSYSTEM", "events": [{"introduced": "6.1.0"}, {"fixed": "6.1.3"}]},
                                 {"type": "ECOSYSTEM", "events": [{"introduced": "6.2.0"}, {"fixed": "6.2.1"}]}]}],
        "references": [{"url": "https://example.test/spring"}],
    },
    "DSA-openssl-1": {
        "id": "DSA-openssl-1", "aliases": ["CVE-2026-2002"], "summary": "openssl issue",
        "database_specific": {"severity": "medium"},
        "affected": [{"package": {"ecosystem": "Debian:12", "name": "openssl"},
                      "ranges": [{"type": "ECOSYSTEM", "events": [{"introduced": "0"}, {"fixed": "3.0.15-1~deb12u1"}]}]}],
    },
    "GO-istio-1": {
        "id": "GO-istio-1", "aliases": ["CVE-2026-3003"], "summary": "istio authz bypass",
        "severity": [{"type": "CVSS_V3", "score": "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:L/I:L/A:N"}],
        "affected": [{"package": {"ecosystem": "Go", "name": "istio.io/istio"},
                      "ranges": [{"type": "SEMVER", "events": [{"introduced": "0"}, {"fixed": "1.31.6"}]}]}],
    },
}


class FakeResp:
    def __init__(self, data):
        self._d = data

    def raise_for_status(self):
        pass

    def json(self):
        return self._d


class FakeSession:
    def post(self, url, json=None, timeout=None):
        results = []
        for q in json["queries"]:
            name = q["package"]["name"]
            ids = {"org.springframework:spring-core": ["GHSA-spring-1"], "openssl": ["DSA-openssl-1"],
                   "istio.io/istio": ["GO-istio-1"]}.get(name, [])
            results.append({"vulns": [{"id": i} for i in ids]} if ids else {})
        return FakeResp({"results": results})

    def get(self, url, timeout=None):
        return FakeResp(VULNS[url.rsplit("/", 1)[1]])


def _components():
    comps = load_cyclonedx(json.loads((FX / "backend.cdx.json").read_text()), "a3-dev-relief-backend", "internet", "backend")
    plat, _ = load_inventory(str(FX / "platform-assets.json"))
    return comps + plat


def test_end_to_end():
    findings = build_findings(_components(), OsvClient(session=FakeSession()),
                              kev={"CVE-2026-3003"}, epss={"CVE-2026-1001": 0.02})
    by = {f.vuln_id: f for f in findings}

    spring = by["GHSA-spring-1"]
    assert spring.fixed_version == "6.1.3" and spring.update_type == "patch"
    assert spring.priority == "P1"  # 인터넷 노출 + CVSS 9.8
    assert spring.auto_fix_candidate is True

    ossl = by["DSA-openssl-1"]
    assert ossl.update_type == "os-package" and ossl.priority == "P3"  # 등급 medium → 5.0
    assert ossl.auto_fix_candidate is True

    istio = by["GO-istio-1"]
    assert istio.in_kev and istio.priority == "P1"  # KEV 등재
    assert istio.asset_kind == "platform" and istio.auto_fix_candidate is False  # 플랫폼은 사람 검토
    assert istio.update_via == "chart_versions.istio"

    assert findings[0].priority == "P1"  # 우선순위 순 정렬


def test_state_only_new():
    findings = build_findings(_components(), OsvClient(session=FakeSession()), kev=set(), epss={})
    new1, st = split_new(findings, {"seen": {}})
    assert len(new1) == 3
    new2, st2 = split_new(findings, st)
    assert new2 == []  # 두 번째 실행엔 새 것 없음
    new3, _ = split_new(findings[:1], st2)  # 나머지가 고쳐져 사라지면 상태에서도 빠짐
    assert new3 == []
