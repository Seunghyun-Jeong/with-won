"""자산 읽기 — CI 가 만든 앱 이미지 SBOM(CycloneDX) + 45-platform 의 자산 목록(platform-assets.json)"""
from __future__ import annotations

import json
import pathlib
from typing import Iterable, Optional
from urllib.parse import parse_qs, unquote

from .models import Component

# purl 종류 → OSV 생태계
_PURL_ECOSYSTEM = {
    "maven": "Maven",
    "npm": "npm",
    "pypi": "PyPI",
    "golang": "Go",
    "cargo": "crates.io",
    "gem": "RubyGems",
    "nuget": "NuGet",
    "composer": "Packagist",
}


def _split_purl(purl: str) -> tuple[str, str, str, str, dict]:
    """pkg:type/namespace/name@version?qualifiers → (type, namespace, name, version, qualifiers)"""
    body = purl[len("pkg:"):]
    body, _, query = body.partition("?")
    body, _, _subpath = body.partition("#")
    path, _, version = body.rpartition("@") if "@" in body else (body, "", "")
    parts = path.split("/")
    ptype = parts[0].lower()
    name = unquote(parts[-1])
    namespace = "/".join(unquote(p) for p in parts[1:-1])
    qualifiers = {k: v[0] for k, v in parse_qs(query).items()}
    return ptype, namespace, name, unquote(version), qualifiers


def _os_ecosystem(ptype: str, namespace: str, distro: str) -> Optional[str]:
    """deb/apk 배포판 → OSV 생태계 이름 (Debian:12, Ubuntu:24.04:LTS, Alpine:v3.20)"""
    d = distro.lower()
    if ptype == "deb" and (namespace == "debian" or d.startswith("debian")):
        major = d.replace("debian-", "").split(".")[0]
        return f"Debian:{major}" if major.isdigit() else "Debian"
    if ptype == "deb" and (namespace == "ubuntu" or d.startswith("ubuntu")):
        ver = d.replace("ubuntu-", "")
        lts = ver.endswith(".04") and int(ver.split(".")[0]) % 2 == 0 if ver[:2].isdigit() else False
        return f"Ubuntu:{ver}:LTS" if lts else f"Ubuntu:{ver}"
    if ptype == "apk" and (namespace == "alpine" or d):
        mm = ".".join(d.split(".")[:2])
        return f"Alpine:v{mm}" if mm else "Alpine"
    return None


def component_from_cyclonedx(c: dict, asset: str, exposure: str, owner: str) -> Optional[Component]:
    purl = c.get("purl")
    if not purl or not purl.startswith("pkg:"):
        return None
    ptype, namespace, name, version, q = _split_purl(purl)
    if not version:
        return None

    props = {p.get("name"): p.get("value") for p in c.get("properties", []) or []}
    if ptype in ("deb", "apk"):
        ecosystem = _os_ecosystem(ptype, namespace, q.get("distro", ""))
        # OSV 의 배포판 취약점은 "소스 패키지" 이름 기준 (libssl3 → openssl). Trivy 가 속성으로 준다
        name = props.get("aquasecurity:trivy:SrcName", name)
        version = props.get("aquasecurity:trivy:SrcVersion", version)
        rel = props.get("aquasecurity:trivy:SrcRelease")
        if rel and ptype == "deb" and "-" not in version:
            version = f"{version}-{rel}"
        # epoch(1: 같은 앞자리)이 빠지면 1:1.2.8 > 1.2.13 처럼 비교가 뒤집혀 고쳐진 것도 취약으로 잡힌다
        epoch = props.get("aquasecurity:trivy:SrcEpoch") or q.get("epoch")
        if epoch and epoch != "0" and ":" not in version:
            version = f"{epoch}:{version}"
    else:
        ecosystem = _PURL_ECOSYSTEM.get(ptype)
        if ptype == "maven" and namespace:
            name = f"{namespace}:{name}"
        elif ptype in ("npm",) and namespace:
            name = f"{namespace}/{name}"
        elif ptype == "golang" and namespace:
            name = f"{namespace}/{name}"
            version = version.lstrip("v")
    if not ecosystem:
        return None
    return Component(
        name=name,
        version=version,
        ecosystem=ecosystem,
        asset=asset,
        asset_kind="app-image",
        exposure=exposure,
        owner=owner,
        purl=purl,
    )


def load_cyclonedx(doc: dict, asset: str, exposure: str = "internal", owner: str = "unknown") -> list[Component]:
    seen: set[tuple] = set()
    out: list[Component] = []
    stack = list(doc.get("components", []) or [])
    while stack:  # 중첩 components 도 펼친다
        c = stack.pop()
        stack.extend(c.get("components", []) or [])
        comp = component_from_cyclonedx(c, asset, exposure, owner)
        if comp and (comp.ecosystem, comp.name, comp.version) not in seen:
            seen.add((comp.ecosystem, comp.name, comp.version))
            out.append(comp)
    return out


def asset_name_from_key(key: str) -> str:
    """apps/a3-dev-relief-backend/latest.cdx.json → a3-dev-relief-backend"""
    parts = key.split("/")
    return parts[-2] if len(parts) >= 2 else pathlib.Path(key).stem


def load_sbom_dir(path: str, owners: dict[str, str], exposures: dict[str, str]) -> list[Component]:
    """로컬 폴더: <asset>/latest.cdx.json 또는 <asset>.cdx.json"""
    out: list[Component] = []
    for f in sorted(pathlib.Path(path).rglob("*.cdx.json")):
        if f.name not in ("latest.cdx.json",) and f.parent != pathlib.Path(path):
            continue  # 태그별 이력 파일은 건너뛰고 latest 만
        asset = f.parent.name if f.name == "latest.cdx.json" else f.name.replace(".cdx.json", "")
        out += load_cyclonedx(json.loads(f.read_text()), asset, exposures.get(asset, "internal"), owners.get(asset, "unknown"))
    return out


def load_sbom_s3(bucket: str, owners: dict[str, str], exposures: dict[str, str], prefix: str = "apps/", s3=None) -> list[Component]:
    """S3: apps/<asset>/latest.cdx.json (CI 가 올린 최신 SBOM)"""
    if s3 is None:
        import boto3

        s3 = boto3.client("s3")
    out: list[Component] = []
    for page in s3.get_paginator("list_objects_v2").paginate(Bucket=bucket, Prefix=prefix):
        for obj in page.get("Contents", []):
            key = obj["Key"]
            if not key.endswith("/latest.cdx.json"):
                continue
            asset = asset_name_from_key(key)
            doc = json.loads(s3.get_object(Bucket=bucket, Key=key)["Body"].read())
            out += load_cyclonedx(doc, asset, exposures.get(asset, "internal"), owners.get(asset, "unknown"))
    return out


def load_inventory(path: str) -> tuple[list[Component], dict]:
    """자산 목록(platform-assets.json) → 플랫폼 부품 + 앱 담당자 정보"""
    data = json.loads(pathlib.Path(path).read_text())
    comps = [
        Component(
            name=a.get("package") or a["id"],
            version=str(a["version"]),
            ecosystem=a.get("ecosystem"),
            asset=a["id"],
            asset_kind="platform",
            exposure=a.get("exposure", "internal"),
            owner=a.get("owner", "infra"),
            cpe=a.get("cpe"),
            update_via=a.get("update_via"),
        )
        for a in data.get("assets", [])
    ]
    return comps, data.get("apps", {})


def osv_queryable(components: Iterable[Component]) -> list[Component]:
    return [c for c in components if c.ecosystem]
