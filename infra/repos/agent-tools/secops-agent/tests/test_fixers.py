import json
import xml.dom.minidom

from secops.fixers import Fix, fix_dockerfile, fix_gradle, fix_package_json, fix_pom, fix_requirements, plan_fixes

POM = """<project>
  <modelVersion>4.0.0</modelVersion>
  <parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.5.0</version>
  </parent>
  <dependencies>
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
      <groupId>com.fasterxml.jackson.core</groupId>
      <artifactId>jackson-databind</artifactId>
      <version>2.15.0</version>
    </dependency>
  </dependencies>
</project>
"""


def _fx(pkg, ver, eco="Maven", why="CVE-2026-0001"):
    return Fix(pkg, ver, why, eco)


def test_pom_creates_dependency_management_and_bumps_direct():
    out, ok, skip = fix_pom(POM, [_fx("org.apache.tomcat.embed:tomcat-embed-core", "10.1.99"), _fx("com.fasterxml.jackson.core:jackson-databind", "2.15.4")])
    xml.dom.minidom.parseString(out)  # 여전히 올바른 XML
    assert len(ok) == 2 and not skip
    assert "<dependencyManagement>" in out
    assert "<artifactId>tomcat-embed-core</artifactId>" in out
    # 직접 선언된 버전은 그 자리에서 수정
    assert "<version>2.15.0</version>" not in out
    assert out.count("<version>2.15.4</version>") == 2


def test_pom_updates_existing_managed_block_idempotent():
    once, _, _ = fix_pom(POM, [_fx("org.yaml:snakeyaml", "2.2")])
    twice, _, _ = fix_pom(once, [_fx("org.yaml:snakeyaml", "2.3", why="CVE-2026-0002"), _fx("io.netty:netty-codec", "4.1.120.Final")])
    xml.dom.minidom.parseString(twice)
    assert twice.count("a3-secops:begin") == 1
    assert "<version>2.3</version>" in twice and "<version>2.2</version>" not in twice
    assert "netty-codec" in twice


def test_pom_existing_dependency_management():
    pom = POM.replace("  <dependencies>", "  <dependencyManagement>\n    <dependencies>\n    </dependencies>\n  </dependencyManagement>\n  <dependencies>", 1)
    out, ok, _ = fix_pom(pom, [_fx("org.yaml:snakeyaml", "2.2")])
    xml.dom.minidom.parseString(out)
    assert out.count("<dependencyManagement>") == 1 and "snakeyaml" in out


def test_gradle_groovy_and_kotlin():
    g, ok, _ = fix_gradle("plugins { id 'java' }\n", [_fx("org.yaml:snakeyaml", "2.2")])
    assert "implementation('org.yaml:snakeyaml:2.2') { because 'CVE-2026-0001' }" in g
    g2, _, _ = fix_gradle(g, [_fx("org.yaml:snakeyaml", "2.3"), _fx("io.netty:netty-codec", "4.1.120.Final")])
    assert g2.count("a3-secops:begin") == 1 and "snakeyaml:2.3" in g2 and "netty-codec:4.1.120.Final" in g2
    k, _, _ = fix_gradle("plugins { java }\n", [_fx("org.yaml:snakeyaml", "2.2")], kotlin=True)
    assert 'implementation("org.yaml:snakeyaml:2.2") { because("CVE-2026-0001") }' in k


def test_package_json_direct_and_override():
    pj = json.dumps({"name": "fe", "dependencies": {"axios": "^1.6.0"}}, indent=2) + "\n"
    out, ok, _ = fix_package_json(pj, [_fx("axios", "1.8.2", "npm"), _fx("braces", "3.0.3", "npm")])
    d = json.loads(out)
    assert d["dependencies"]["axios"] == "^1.8.2"
    assert d["overrides"]["braces"] == "3.0.3"
    assert out.endswith("\n")


def test_requirements():
    out, ok, _ = fix_requirements("fastapi==0.110.0\nurllib3[socks]==2.0.0 ; python_version>'3'\n", [_fx("urllib3", "2.2.2", "PyPI"), _fx("jinja2", "3.1.4", "PyPI")])
    assert "urllib3[socks]==2.2.2 ; python_version>'3'" in out
    assert "jinja2>=3.1.4" in out


def test_dockerfile_refresh_and_digest_skip():
    out, ok, skip = fix_dockerfile("FROM maven:3.9 AS build\nRUN mvn package\nFROM eclipse-temurin:21-jre\nCOPY app.jar .\n",
                                   [_fx("openssl", "3.0.15-1~deb12u1", "Debian:12")], today="2026-12-01")
    lines = out.splitlines()
    assert lines[lines.index("FROM eclipse-temurin:21-jre") - 1].startswith("# a3-secops: base image refresh 2026-12-01")
    again, _, _ = fix_dockerfile(out, [_fx("openssl", "x", "Debian:12")], today="2026-12-02")
    assert again.count("a3-secops: base image refresh") == 1
    _, ok2, skip2 = fix_dockerfile("FROM python:3.12@sha256:abc\n", [_fx("openssl", "x", "Debian:12")])
    assert not ok2 and "다이제스트" in skip2[0][1]


def test_plan_routes_by_ecosystem_and_lockfile():
    files = {"pom.xml": POM, "Dockerfile": "FROM eclipse-temurin:21-jre\n", "package.json": "{}", "package-lock.json": "{}"}
    plan = plan_fixes("backend", files, [_fx("org.yaml:snakeyaml", "2.2"), _fx("openssl", "3", "Debian:12"), _fx("axios", "1.8.2", "npm")])
    paths = sorted(c.path for c in plan.changes)
    assert paths == ["backend/Dockerfile", "backend/pom.xml"]
    assert any("lock" in why for _, why in plan.skipped)
