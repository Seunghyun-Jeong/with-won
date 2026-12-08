"""수정기 — 취약한 부품의 버전을 올리는 '파일 수정'만 담당 (순수 함수: 입력 텍스트 → 새 텍스트)

원칙
  - 에이전트가 관리하는 구역(a3-secops:begin ~ end)에만 쓰고, 그 밖의 코드는 직접 선언된 버전 한 줄만 고친다
  - 확신이 없으면 고치지 않고 skipped 에 이유를 남긴다 → Slack 에 '수동 조치 안내'로 간다
  - 실제 반영은 MR → CI(빌드·테스트) 통과 → 사람이 Accept 해야만 일어난다

생태계별 방법
  Maven  pom.xml          <dependencyManagement> 에 버전 고정 (간접 의존성도 적용) + 직접 선언된 <version> 은 그 자리에서 수정
  Maven  build.gradle(.kts) dependencies { constraints { implementation('g:a:v') } } (간접 의존성도 적용)
  npm    package.json     직접 의존성은 버전 범위 수정, 간접 의존성은 "overrides" (package-lock.json 이 있으면 자동 수정 안 함)
  PyPI   requirements.txt 고정된 줄 수정, 없으면 'pkg>=버전' 추가
  OS     Dockerfile       베이스 이미지 새로 받기 (표시 주석 갱신 → 머지 시 CI 가 --pull 로 재빌드)
"""
from __future__ import annotations

import datetime as dt
import json
import re
from dataclasses import dataclass, field
from typing import Optional


@dataclass
class Fix:
    """고칠 것 하나: 패키지 → 목표 버전 (이유 = CVE 목록)"""

    package: str  # Maven: group:artifact, npm: name 또는 @scope/name, PyPI: name, OS: 소스 패키지 이름
    version: str
    reason: str  # 예: "CVE-2026-1234"
    ecosystem: str


@dataclass
class FileChange:
    path: str
    content: str
    applied: list[Fix] = field(default_factory=list)


@dataclass
class FixPlan:
    changes: list[FileChange] = field(default_factory=list)
    skipped: list[tuple[Fix, str]] = field(default_factory=list)  # (Fix, 이유)

    @property
    def applied(self) -> list[Fix]:
        return [f for c in self.changes for f in c.applied]


MARK = "a3-secops"


# =========================================================================== Maven (pom.xml)
_DEP_RE = re.compile(r"<dependency>(?P<body>.*?)</dependency>", re.S)


def _tag(body: str, name: str) -> Optional[str]:
    m = re.search(rf"<{name}>\s*([^<]+?)\s*</{name}>", body)
    return m.group(1) if m else None


def fix_pom(text: str, fixes: list[Fix]) -> tuple[str, list[Fix], list[tuple[Fix, str]]]:
    applied, skipped = [], []
    managed: list[Fix] = []
    for fx in fixes:
        if ":" not in fx.package:
            skipped.append((fx, "Maven 좌표(group:artifact) 형식 아님"))
            continue
        g, a = fx.package.split(":", 1)

        def _bump(m: re.Match, g=g, a=a, fx=fx) -> str:
            body = m.group("body")
            if _tag(body, "groupId") == g and _tag(body, "artifactId") == a:
                ver = _tag(body, "version")
                if ver and not ver.startswith("${"):
                    return re.sub(r"<version>\s*" + re.escape(ver) + r"\s*</version>", f"<version>{fx.version}</version>", m.group(0), count=1)
            return m.group(0)

        # 관리 구역 밖에서 직접 선언된 리터럴 버전은 그 자리에서 수정 (dependencyManagement 보다 우선하므로)
        outside, inside = _split_managed(text, "<!-- " + MARK + ":begin", MARK + ":end -->")
        outside = _DEP_RE.sub(_bump, outside)
        text = _join_managed(outside, inside)
        managed.append(fx)
        applied.append(fx)
    if managed:
        text = _upsert_pom_block(text, managed)
    return text, applied, skipped


def _split_managed(text: str, begin: str, end: str) -> tuple[str, Optional[tuple[int, int, str]]]:
    b = text.find(begin)
    if b < 0:
        return text, None
    e = text.find(end, b)
    if e < 0:
        return text, None
    e += len(end)
    return text[:b] + "\x00" + text[e:], (b, e, text[b:e])


def _join_managed(outside: str, inside) -> str:
    if inside is None:
        return outside
    return outside.replace("\x00", inside[2], 1)


def _pom_entries(block: str) -> dict[str, tuple[str, str]]:
    out = {}
    for m in _DEP_RE.finditer(block):
        body = m.group("body")
        g, a, v = _tag(body, "groupId"), _tag(body, "artifactId"), _tag(body, "version")
        why = re.search(r"<!--\s*(.*?)\s*-->", body)
        if g and a and v:
            out[f"{g}:{a}"] = (v, why.group(1) if why else "")
    return out


def _render_pom_block(entries: dict[str, tuple[str, str]], indent: str) -> str:
    lines = [f"<!-- {MARK}:begin (보안 에이전트가 관리 — 직접 수정하지 마세요) -->"]
    for ga in sorted(entries):
        v, why = entries[ga]
        g, a = ga.split(":", 1)
        lines += [
            f"{indent}<dependency>",
            f"{indent}  <!-- {why} -->" if why else None,
            f"{indent}  <groupId>{g}</groupId>",
            f"{indent}  <artifactId>{a}</artifactId>",
            f"{indent}  <version>{v}</version>",
            f"{indent}</dependency>",
        ]
    lines.append(f"{indent}<!-- {MARK}:end -->")
    return "\n".join(x for x in lines if x is not None)


def _upsert_pom_block(text: str, fixes: list[Fix]) -> str:
    begin, end = f"<!-- {MARK}:begin", f"{MARK}:end -->"
    b = text.find(begin)
    if b >= 0:
        e = text.find(end, b) + len(end)
        entries = _pom_entries(text[b:e])
        for fx in fixes:
            entries[fx.package] = (fx.version, fx.reason)
        line_start = text.rfind("\n", 0, b) + 1
        indent = text[line_start:b]
        return text[:b] + _render_pom_block(entries, indent) + text[e:]

    entries = {fx.package: (fx.version, fx.reason) for fx in fixes}
    dm = re.search(r"<dependencyManagement>\s*<dependencies>", text)
    if dm:
        # 기존 dependencyManagement 의 맨 앞에 넣는다 (먼저 선언된 것이 BOM 보다 우선)
        line_start = text.rfind("\n", 0, dm.start()) + 1
        base = re.match(r"[ \t]*", text[line_start:]).group(0)
        indent = base + "    "
        return text[: dm.end()] + "\n" + indent + _render_pom_block(entries, indent) + text[dm.end():]
    # 없으면 <dependencies> 앞에 새로 만든다
    deps = re.search(r"\n([ \t]*)<dependencies>", text)
    if not deps:
        raise ValueError("pom.xml 에 <dependencies> 가 없음")
    base = deps.group(1)
    i1, i2 = base + "  ", base + "    "
    block = (
        f"\n{base}<dependencyManagement>\n{i1}<dependencies>\n{i2}"
        + _render_pom_block(entries, i2)
        + f"\n{i1}</dependencies>\n{base}</dependencyManagement>"
    )
    return text[: deps.start()] + block + text[deps.start():]


# =========================================================================== Gradle
def fix_gradle(text: str, fixes: list[Fix], kotlin: bool = False) -> tuple[str, list[Fix], list[tuple[Fix, str]]]:
    applied, skipped = [], []
    begin, end = f"// {MARK}:begin", f"// {MARK}:end"
    entries: dict[str, tuple[str, str]] = {}
    b = text.find(begin)
    if b >= 0:
        e = text.find(end, b) + len(end)
        for m in re.finditer(r"implementation\(\s*['\"]([^:'\"]+:[^:'\"]+):([^'\"]+)['\"]\s*\)\s*\{\s*because\s*\(?\s*['\"]([^'\"]*)['\"]", text[b:e]):
            entries[m.group(1)] = (m.group(2), m.group(3))
    for fx in fixes:
        if ":" not in fx.package:
            skipped.append((fx, "Maven 좌표 형식 아님"))
            continue
        entries[fx.package] = (fx.version, fx.reason)
        applied.append(fx)
    if not applied:
        return text, applied, skipped

    q = '"' if kotlin else "'"
    lines = [f"{begin} (보안 에이전트가 관리 — 간접 의존성까지 최소 버전 강제. 직접 수정하지 마세요)", "dependencies {", "    constraints {"]
    for ga in sorted(entries):
        v, why = entries[ga]
        because = f'because("{why}")' if kotlin else f"because '{why}'"
        lines.append(f"        implementation({q}{ga}:{v}{q}) {{ {because} }}")
    lines += ["    }", "}", end]
    block = "\n".join(lines)
    if b >= 0:
        return text[:b] + block + text[e:], applied, skipped
    sep = "" if text.endswith("\n") else "\n"
    return text + sep + "\n" + block + "\n", applied, skipped


# =========================================================================== npm
def fix_package_json(text: str, fixes: list[Fix]) -> tuple[str, list[Fix], list[tuple[Fix, str]]]:
    applied, skipped = [], []
    data = json.loads(text)
    indent = 2
    m = re.search(r'\n( +)"', text)
    if m:
        indent = len(m.group(1))
    for fx in fixes:
        done = False
        for sec in ("dependencies", "devDependencies", "optionalDependencies"):
            deps = data.get(sec) or {}
            if fx.package in deps:
                cur = deps[fx.package]
                prefix = cur[0] if cur[:1] in ("^", "~") else ""
                if cur.startswith(("file:", "git", "http", "workspace:", "npm:")):
                    skipped.append((fx, f"{sec} 의 {fx.package} 가 버전 범위가 아님 ({cur})"))
                    done = True
                    break
                deps[fx.package] = f"{prefix}{fx.version}"
                done = True
                applied.append(fx)
                break
        if not done:
            data.setdefault("overrides", {})[fx.package] = fx.version
            applied.append(fx)
    out = json.dumps(data, ensure_ascii=False, indent=indent)
    return out + ("\n" if text.endswith("\n") else ""), applied, skipped


# =========================================================================== PyPI
def _norm(name: str) -> str:
    return re.sub(r"[-_.]+", "-", name).lower()


def fix_requirements(text: str, fixes: list[Fix]) -> tuple[str, list[Fix], list[tuple[Fix, str]]]:
    applied, skipped = [], []
    lines = text.splitlines()
    for fx in fixes:
        hit = False
        for i, line in enumerate(lines):
            m = re.match(r"^\s*([A-Za-z0-9][A-Za-z0-9._-]*)(\[[^\]]*\])?\s*(==|>=|~=|<=|>|<)?\s*([^\s;#]*)(.*)$", line)
            if m and _norm(m.group(1)) == _norm(fx.package):
                extras = m.group(2) or ""
                rest = m.group(5) or ""
                op = "==" if m.group(3) == "==" else ">="
                lines[i] = f"{m.group(1)}{extras}{op}{fx.version}{rest}"
                hit = True
        if not hit:
            lines.append(f"{fx.package}>={fx.version}  # {MARK}: {fx.reason}")
        applied.append(fx)
    return "\n".join(lines) + ("\n" if text.endswith("\n") or not text else ""), applied, skipped


# =========================================================================== OS 패키지 (Dockerfile)
def fix_dockerfile(text: str, fixes: list[Fix], today: Optional[str] = None) -> tuple[str, list[Fix], list[tuple[Fix, str]]]:
    """OS 패키지(openssl 등)는 베이스 이미지 안에 있다 → 같은 태그를 새로 받아 재빌드하면 대부분 해결

    다이제스트(@sha256)로 고정된 이미지는 자동으로 못 올린다 → 안내로
    """
    froms = [l for l in text.splitlines() if re.match(r"^\s*FROM\s", l, re.I)]
    if not froms:
        return text, [], [(fx, "Dockerfile 에 FROM 없음") for fx in fixes]
    final = froms[-1]
    if "@sha256:" in final:
        return text, [], [(fx, "베이스 이미지가 다이제스트로 고정됨 → 새 다이제스트로 직접 교체 필요") for fx in fixes]
    today = today or dt.date.today().isoformat()
    reasons = ", ".join(sorted({fx.reason for fx in fixes}))
    marker = f"# {MARK}: base image refresh {today} ({reasons}) — CI 가 --pull 로 최신 패치 베이스를 받는다"
    lines = text.splitlines()
    lines = [l for l in lines if not l.startswith(f"# {MARK}: base image refresh")]
    idx = max(i for i, l in enumerate(lines) if l == final)
    lines.insert(idx, marker)
    return "\n".join(lines) + "\n", list(fixes), []


# =========================================================================== 고르기
OS_ECOSYSTEMS = ("Debian", "Ubuntu", "Alpine")


def plan_fixes(component_dir: str, files: dict[str, Optional[str]], fixes: list[Fix]) -> FixPlan:
    """files: {파일이름: 내용 또는 None(없음)} — component 폴더 바로 아래 파일들

    어떤 파일을 고칠지 생태계별로 정하고 수정한다
    """
    plan = FixPlan()
    by_eco: dict[str, list[Fix]] = {}
    for fx in fixes:
        key = "OS" if fx.ecosystem.split(":")[0] in OS_ECOSYSTEMS else fx.ecosystem
        by_eco.setdefault(key, []).append(fx)

    def _path(name: str) -> str:
        return f"{component_dir.rstrip('/')}/{name}" if component_dir else name

    def _apply(name: str, fn, group: list[Fix], **kw) -> None:
        content = files.get(name)
        try:
            new, ok, skip = fn(content, group, **kw)
        except Exception as exc:  # 파일 형식이 예상과 다름 → 자동 수정 포기, 안내로
            plan.skipped += [(fx, f"{name} 수정 실패: {exc}") for fx in group]
            return
        plan.skipped += skip
        if ok and new != content:
            plan.changes.append(FileChange(_path(name), new, ok))

    for eco, group in by_eco.items():
        if eco == "Maven":
            if files.get("pom.xml") is not None:
                _apply("pom.xml", fix_pom, group)
            elif files.get("build.gradle.kts") is not None:
                _apply("build.gradle.kts", fix_gradle, group, kotlin=True)
            elif files.get("build.gradle") is not None:
                _apply("build.gradle", fix_gradle, group)
            else:
                plan.skipped += [(fx, "pom.xml / build.gradle 없음") for fx in group]
        elif eco == "npm":
            if files.get("package.json") is None:
                plan.skipped += [(fx, "package.json 없음") for fx in group]
            elif files.get("package-lock.json") is not None or files.get("yarn.lock") is not None or files.get("pnpm-lock.yaml") is not None:
                plan.skipped += [(fx, "lock 파일이 있어 재생성 필요 (npm install 후 lock 까지 커밋)") for fx in group]
            else:
                _apply("package.json", fix_package_json, group)
        elif eco == "PyPI":
            if files.get("requirements.txt") is None:
                plan.skipped += [(fx, "requirements.txt 없음") for fx in group]
            else:
                _apply("requirements.txt", fix_requirements, group)
        elif eco == "OS":
            if files.get("Dockerfile") is None:
                plan.skipped += [(fx, "Dockerfile 없음") for fx in group]
            else:
                _apply("Dockerfile", fix_dockerfile, group)
        else:
            plan.skipped += [(fx, f"{eco} 생태계는 자동 수정 미지원") for fx in group]
    return plan


CANDIDATE_FILES = (
    "pom.xml", "build.gradle", "build.gradle.kts", "package.json", "package-lock.json", "yarn.lock",
    "pnpm-lock.yaml", "requirements.txt", "Dockerfile",
)
