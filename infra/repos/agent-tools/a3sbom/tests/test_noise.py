"""오탐 줄이기 — 2026-12-01 첫 실행에서 실제로 나온 것들
  zlib 1.2.13 이 '1:1.2.8 에서 고쳐짐' 으로 걸림 (epoch 누락), 배포판 미조치 CVE 가 P2 로 쏟아짐"""
from a3sbom.models import Component, Vulnerability
from a3sbom.scan import build_findings
from a3sbom.sources import component_from_cyclonedx


def test_epoch_from_trivy_props():
    c = component_from_cyclonedx({
        "purl": "pkg:deb/debian/zlib1g@1.2.13.dfsg-1?arch=amd64&distro=debian-12.15&epoch=1",
        "properties": [
            {"name": "aquasecurity:trivy:SrcName", "value": "zlib"},
            {"name": "aquasecurity:trivy:SrcVersion", "value": "1.2.13.dfsg"},
            {"name": "aquasecurity:trivy:SrcRelease", "value": "1"},
            {"name": "aquasecurity:trivy:SrcEpoch", "value": "1"},
        ],
    }, "img", "internal", "infra")
    assert (c.name, c.version, c.ecosystem) == ("zlib", "1:1.2.13.dfsg-1", "Debian:12")


class FakeOsv:
    def __init__(self, vulns):
        self.vulns = vulns

    def query_batch(self, comps):
        return {i: list(self.vulns) for i in range(len(comps))}

    def get_many(self, ids):
        return {v: self.vulns[v] for v in ids}


def _comp(version="1:1.2.13.dfsg-1"):
    return Component(name="zlib", version=version, ecosystem="Debian:12", asset="img", asset_kind="app-image")


def test_already_fixed_is_dropped_and_unfixed_os_is_p4():
    vulns = {
        "DEBIAN-CVE-2016-9841": Vulnerability(id="DEBIAN-CVE-2016-9841", cvss_score=9.8,
                                              fixed_versions={"Debian:12|zlib": ["1:1.2.8.dfsg-4"]}),
        "DEBIAN-CVE-2023-45853": Vulnerability(id="DEBIAN-CVE-2023-45853", cvss_score=9.8, upstream=["CVE-2023-45853"]),
    }
    fs = build_findings([_comp()], FakeOsv(vulns), kev=set(), epss={})
    assert [f.vuln_id for f in fs] == ["DEBIAN-CVE-2023-45853"]  # 이미 고쳐진 건 제외
    assert fs[0].priority == "P4" and fs[0].cve_ids == ["CVE-2023-45853"]


def test_unfixed_os_in_kev_stays_high():
    vulns = {"DEBIAN-CVE-2023-45853": Vulnerability(id="DEBIAN-CVE-2023-45853", cvss_score=9.8)}
    fs = build_findings([_comp()], FakeOsv(vulns), kev={"CVE-2023-45853"}, epss={})
    assert fs[0].priority == "P1"
