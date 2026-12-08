"""데이터 구조 — 전부 JSON 으로 그대로 내보낼 수 있게 dataclass"""
from __future__ import annotations

import re

from dataclasses import asdict, dataclass, field
from typing import Optional


@dataclass(frozen=True)
class Component:
    """우리가 쓰는 부품 하나 (라이브러리·OS 패키지·플랫폼)"""

    name: str  # OSV 패키지 이름 (예: org.springframework:spring-core, istio.io/istio)
    version: str
    ecosystem: Optional[str]  # OSV 생태계 (Maven, npm, PyPI, Go, Debian:12, Alpine:v3.20 …). 없으면 cpe 로만
    asset: str  # 어느 자산에 들어 있나 (예: a3-dev-relief-backend, istio)
    asset_kind: str  # app-image | platform
    exposure: str = "internal"  # internet | internal
    owner: str = "infra"
    purl: Optional[str] = None
    cpe: Optional[str] = None
    update_via: Optional[str] = None  # 어디를 고치면 버전이 바뀌나 (자산 목록에서)


@dataclass
class Vulnerability:
    id: str  # OSV ID (GHSA-…, PYSEC-…, CVE-…)
    aliases: list[str] = field(default_factory=list)
    summary: str = ""
    details: str = ""
    cvss_score: Optional[float] = None
    cvss_vector: Optional[str] = None
    severity_label: Optional[str] = None  # GHSA 등이 주는 LOW/MODERATE/HIGH/CRITICAL
    published: Optional[str] = None
    modified: Optional[str] = None
    references: list[str] = field(default_factory=list)
    upstream: list[str] = field(default_factory=list)  # 배포판 취약점의 원래 CVE (OSV "upstream")
    # 생태계·패키지별 고쳐진 버전 목록 (OSV affected.ranges 의 "fixed")
    fixed_versions: dict[str, list[str]] = field(default_factory=dict)

    @property
    def cve_ids(self) -> list[str]:
        ids = []
        for a in [self.id, *self.aliases, *self.upstream]:
            # 배포판 ID(DEBIAN-CVE-…, UBUNTU-CVE-…)도 원래 CVE 번호로
            m = re.search(r"CVE-\d{4}-\d+", a)
            if m:
                ids.append(m.group(0))
        return sorted(set(ids))


@dataclass
class Finding:
    """"우리 자산 X 의 부품 Y 가 취약점 Z 에 해당" 한 건 = 에이전트가 처리할 단위"""

    key: str  # 중복 제거 키: asset|component|vuln
    vuln_id: str
    cve_ids: list[str]
    summary: str
    asset: str
    asset_kind: str
    owner: str
    exposure: str
    component: str
    ecosystem: Optional[str]
    current_version: str
    fixed_version: Optional[str]  # 현재 버전보다 높은 것 중 가장 낮은 수정 버전
    update_type: str  # patch | minor | major | none(수정 버전 없음) | unknown
    update_via: Optional[str]
    cvss_score: Optional[float]
    in_kev: bool  # CISA KEV (실제 공격에 쓰이는 중)
    epss: Optional[float]  # 30일 안에 공격될 확률 (0~1)
    priority: str  # P1 | P2 | P3 | P4
    priority_reasons: list[str]
    auto_fix_candidate: bool  # Accept 한 번으로 적용 가능한 단순 업데이트인가
    references: list[str]

    def to_dict(self) -> dict:
        return asdict(self)
