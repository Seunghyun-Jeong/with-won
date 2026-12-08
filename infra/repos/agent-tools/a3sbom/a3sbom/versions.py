"""생태계별 버전 비교 + 업데이트 종류(patch/minor/major) 판단"""
from __future__ import annotations

import re
from functools import cmp_to_key
from typing import Optional

from packaging.version import InvalidVersion, Version


# ---------------------------------------------------------------------------
# Debian/Ubuntu (dpkg 규칙: epoch:upstream-revision, '~' 는 무엇보다 앞)
# ---------------------------------------------------------------------------
def _dpkg_order(ch: str) -> int:
    if ch == "~":
        return -1
    if ch.isdigit():
        return 0
    if ch.isalpha():
        return ord(ch)
    return ord(ch) + 256


def _dpkg_part_cmp(a: str, b: str) -> int:
    ia = ib = 0
    while ia < len(a) or ib < len(b):
        first_diff = 0
        while (ia < len(a) and not a[ia].isdigit()) or (ib < len(b) and not b[ib].isdigit()):
            ac = _dpkg_order(a[ia]) if ia < len(a) and not a[ia].isdigit() else 0
            bc = _dpkg_order(b[ib]) if ib < len(b) and not b[ib].isdigit() else 0
            if ac != bc:
                return ac - bc
            ia += 1
            ib += 1
        while ia < len(a) and a[ia] == "0":
            ia += 1
        while ib < len(b) and b[ib] == "0":
            ib += 1
        while ia < len(a) and a[ia].isdigit() and ib < len(b) and b[ib].isdigit():
            if not first_diff:
                first_diff = ord(a[ia]) - ord(b[ib])
            ia += 1
            ib += 1
        if ia < len(a) and a[ia].isdigit():
            return 1
        if ib < len(b) and b[ib].isdigit():
            return -1
        if first_diff:
            return first_diff
    return 0


def _dpkg_split(v: str) -> tuple[int, str, str]:
    epoch, _, rest = v.partition(":") if ":" in v else ("0", "", v)
    upstream, _, revision = rest.rpartition("-") if "-" in rest else (rest, "", "0")
    return int(epoch or 0), upstream, revision


def dpkg_cmp(a: str, b: str) -> int:
    ea, ua, ra = _dpkg_split(a)
    eb, ub, rb = _dpkg_split(b)
    if ea != eb:
        return ea - eb
    return _dpkg_part_cmp(ua, ub) or _dpkg_part_cmp(ra, rb)


# ---------------------------------------------------------------------------
# 그 밖 (semver 류 / Maven / Go / npm / Alpine): 숫자·문자 조각 비교
# ---------------------------------------------------------------------------
_TOKEN = re.compile(r"\d+|[a-zA-Z]+")
_PRERELEASE = {"alpha": -4, "a": -4, "beta": -3, "b": -3, "milestone": -2, "m": -2, "rc": -1, "cr": -1, "snapshot": -5}


def _generic_key(v: str) -> list:
    v = v.strip().lstrip("vV")
    key: list = []
    for tok in _TOKEN.findall(v):
        if tok.isdigit():
            key.append((1, int(tok)))
        else:
            t = tok.lower()
            if t in ("final", "ga", "release", "r"):
                continue
            key.append((0, _PRERELEASE.get(t, 0), t))
    return key


def generic_cmp(a: str, b: str) -> int:
    ka, kb = _generic_key(a), _generic_key(b)
    for x, y in zip(ka, kb):
        if x != y:
            return -1 if x < y else 1
    if len(ka) == len(kb):
        return 0
    # 1.0 < 1.0.1, 그런데 1.0 > 1.0-rc1
    longer, sign = (ka, 1) if len(ka) > len(kb) else (kb, -1)
    nxt = longer[min(len(ka), len(kb))]
    return sign * (1 if nxt[0] == 1 else -1)


def compare(ecosystem: Optional[str], a: str, b: str) -> int:
    eco = (ecosystem or "").split(":")[0]
    if eco in ("Debian", "Ubuntu"):
        return dpkg_cmp(a, b)
    if eco == "PyPI":
        try:
            va, vb = Version(a), Version(b)
            return (va > vb) - (va < vb)
        except InvalidVersion:
            pass
    return generic_cmp(a, b)


def sort_versions(ecosystem: Optional[str], versions: list[str]) -> list[str]:
    return sorted(versions, key=cmp_to_key(lambda x, y: compare(ecosystem, x, y)))


def lowest_fix_above(ecosystem: Optional[str], current: str, fixed: list[str]) -> Optional[str]:
    """현재 버전보다 높은 수정 버전 중 가장 낮은 것 = 최소 업데이트"""
    above = [f for f in fixed if compare(ecosystem, f, current) > 0]
    return sort_versions(ecosystem, above)[0] if above else None


def _numeric_parts(v: str) -> list[int]:
    nums = re.findall(r"\d+", v.lstrip("vV").split("+")[0])
    return [int(n) for n in nums[:3]]


def update_type(ecosystem: Optional[str], current: str, fixed: Optional[str]) -> str:
    if not fixed:
        return "none"
    eco = (ecosystem or "").split(":")[0]
    if eco in ("Debian", "Ubuntu", "Alpine"):
        return "os-package"  # 베이스 이미지 재빌드 / 패키지 업데이트
    a, b = _numeric_parts(current), _numeric_parts(fixed)
    if not a or not b:
        return "unknown"
    if a[0] != b[0]:
        return "major"
    if len(a) > 1 and len(b) > 1 and a[1] != b[1]:
        return "minor"
    return "patch"
