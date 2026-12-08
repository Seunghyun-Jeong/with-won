"""전체 흐름: 부품 → OSV 대조 → 수정 버전·업데이트 종류 → KEV·EPSS → 우선순위 → Finding 목록"""
from __future__ import annotations

from typing import Optional

from .models import Component, Finding, Vulnerability
from .osv import OsvClient
from .versions import lowest_fix_above, update_type

OS_ECOSYSTEMS = ("Debian", "Ubuntu", "Alpine")


def prioritize(f_cvss: Optional[float], label: Optional[str], in_kev: bool, epss: Optional[float], exposure: str) -> tuple[str, list[str]]:
    """규칙 기반 우선순위 (LLM 이 아니라 코드가 정한다 → 재현 가능, 설명 가능)

    P1 즉시   : KEV 등재 / 인터넷 노출 + CVSS 9↑ / EPSS 0.5↑
    P2 이번 주: CVSS 7↑ / EPSS 0.1↑ / 내부라도 CVSS 9↑
    P3 계획   : CVSS 4↑
    P4 참고   : 그 밖 (점수 없음 포함)
    """
    reasons: list[str] = []
    score = f_cvss
    if score is None and label:  # 점수가 없으면 출처의 등급으로 대신
        score = {"CRITICAL": 9.0, "HIGH": 7.0, "MODERATE": 5.0, "MEDIUM": 5.0, "LOW": 2.0}.get(label)
        if score is not None:
            reasons.append(f"등급 {label} (CVSS 점수 없음)")
    if in_kev:
        reasons.append("CISA KEV: 실제 공격에 쓰이는 중")
    if epss is not None and epss >= 0.1:
        reasons.append(f"EPSS {epss:.2f} (30일 내 공격 확률)")
    if score is not None:
        reasons.append(f"CVSS {score:.1f}")
    if exposure == "internet":
        reasons.append("인터넷 노출 자산")

    if in_kev or (exposure == "internet" and (score or 0) >= 9.0) or (epss or 0) >= 0.5:
        return "P1", reasons
    if (score or 0) >= 7.0 or (epss or 0) >= 0.1:
        return "P2", reasons
    if (score or 0) >= 4.0:
        return "P3", reasons
    return "P4", reasons


def build_findings(
    components: list[Component],
    osv: OsvClient,
    kev: Optional[set[str]] = None,
    epss: Optional[dict[str, float]] = None,
    epss_fetcher=None,
) -> list[Finding]:
    queryable = [c for c in components if c.ecosystem]
    hits = osv.query_batch(queryable)
    vulns: dict[str, Vulnerability] = osv.get_many(v for ids in hits.values() for v in ids)

    if epss is None and epss_fetcher is not None:
        all_cves = {cve for v in vulns.values() for cve in v.cve_ids}
        epss = epss_fetcher(all_cves) if all_cves else {}
    kev = kev or set()
    epss = epss or {}

    findings: dict[str, Finding] = {}
    for idx, ids in hits.items():
        c = queryable[idx]
        for vid in ids:
            v = vulns[vid]
            fixed_list = v.fixed_versions.get(f"{c.ecosystem}|{c.name}", [])
            fixed = lowest_fix_above(c.ecosystem, c.version, fixed_list)
            if fixed_list and fixed is None:
                # 수정 버전이 있는데 전부 우리 버전 이하 = 이미 고쳐진 버전 (OSV 범위 해석 차이로 걸린 것) → 제외
                continue
            utype = update_type(c.ecosystem, c.version, fixed)
            in_kev = any(cve in kev for cve in v.cve_ids)
            e = max((epss.get(cve, 0.0) for cve in v.cve_ids), default=None) if v.cve_ids else None
            prio, reasons = prioritize(v.cvss_score, v.severity_label, in_kev, e, c.exposure)
            if fixed is None and (c.ecosystem or "").split(":")[0] in OS_ECOSYSTEMS and not in_kev:
                # 배포판이 패치를 안 낸 OS 패키지 = 대부분 배포판이 '영향 적음/조치 안 함'으로 분류한 것
                # (Trivy 도 --ignore-unfixed 로 빼는 건). 할 수 있는 조치가 없어 알림 소음만 됨 → P4 로 낮춤
                prio = "P4"
                reasons = reasons + ["배포판 패치 없음 → 참고용"]
            key = f"{c.asset}|{c.ecosystem}|{c.name}|{v.id}"
            findings[key] = Finding(
                key=key,
                vuln_id=v.id,
                cve_ids=v.cve_ids,
                summary=v.summary,
                asset=c.asset,
                asset_kind=c.asset_kind,
                owner=c.owner,
                exposure=c.exposure,
                component=c.name,
                ecosystem=c.ecosystem,
                current_version=c.version,
                fixed_version=fixed,
                update_type=utype,
                update_via=c.update_via,
                cvss_score=v.cvss_score,
                in_kev=in_kev,
                epss=e,
                priority=prio,
                priority_reasons=reasons,
                # 앱 이미지의 라이브러리·OS 패키지 패치/마이너 업데이트 = MR 하나로 끝나는 단순 건 → Accept 대상
                # 플랫폼(Istio 등)·메이저 업그레이드·수정 버전 없음 = 사람이 검토 (에이전트는 방법 안내)
                auto_fix_candidate=c.asset_kind == "app-image" and utype in ("patch", "minor", "os-package"),
                references=v.references,
            )

    order = {"P1": 0, "P2": 1, "P3": 2, "P4": 3}
    return sorted(findings.values(), key=lambda f: (order[f.priority], -(f.cvss_score or 0), f.asset, f.component))
