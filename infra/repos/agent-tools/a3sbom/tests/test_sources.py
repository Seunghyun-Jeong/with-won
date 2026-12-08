import json
import pathlib

from a3sbom.sources import load_cyclonedx, load_inventory

FX = pathlib.Path(__file__).parent / "fixtures"


def test_cyclonedx_mapping():
    comps = load_cyclonedx(json.loads((FX / "backend.cdx.json").read_text()), "a3-dev-relief-backend", "internet", "backend")
    by = {c.ecosystem: c for c in comps}
    assert by["Maven"].name == "org.springframework:spring-core" and by["Maven"].version == "6.1.0"
    assert by["PyPI"].name == "requests"
    deb = by["Debian:12"]
    assert deb.name == "openssl"  # 바이너리(libssl3)가 아니라 소스 패키지
    assert deb.version == "3.0.11-1~deb12u2"
    assert all(c.asset_kind == "app-image" and c.exposure == "internet" for c in comps)
    assert len(comps) == 3  # purl 없는 app.jar 는 제외


def test_inventory():
    comps, apps = load_inventory(str(FX / "platform-assets.json"))
    istio = next(c for c in comps if c.asset == "istio")
    assert istio.ecosystem == "Go" and istio.name == "istio.io/istio" and istio.asset_kind == "platform"
    gitlab = next(c for c in comps if c.asset == "gitlab")
    assert gitlab.ecosystem is None and gitlab.cpe
    assert apps["owners"]["a3-dev-relief-backend"] == "backend"
