from a3sbom.versions import compare, lowest_fix_above, update_type


def test_dpkg_tilde_sorts_before():
    assert compare("Debian:12", "3.0.11-1~deb12u2", "3.0.11-1") < 0
    assert compare("Debian:12", "3.0.15-1~deb12u1", "3.0.11-1~deb12u2") > 0
    assert compare("Debian:12", "1:1.0-1", "2.0-1") > 0  # epoch


def test_generic_and_pypi():
    assert compare("Maven", "6.1.10", "6.1.9") > 0
    assert compare("Go", "1.31.4", "1.31.10") < 0
    assert compare("Maven", "6.2.0-RC1", "6.2.0") < 0
    assert compare("PyPI", "2.32.0", "2.31.0") > 0
    assert compare("PyPI", "2.32.0rc1", "2.32.0") < 0


def test_lowest_fix_and_type():
    assert lowest_fix_above("Maven", "6.1.0", ["5.3.40", "6.1.14", "6.0.23", "6.1.3"]) == "6.1.3"
    assert lowest_fix_above("Maven", "6.1.20", ["6.1.14"]) is None
    assert update_type("Maven", "6.1.0", "6.1.3") == "patch"
    assert update_type("PyPI", "2.31.0", "2.32.0") == "minor"
    assert update_type("Go", "1.31.4", "2.0.0") == "major"
    assert update_type("Debian:12", "3.0.11-1~deb12u2", "3.0.15-1~deb12u1") == "os-package"
    assert update_type("Maven", "6.1.0", None) == "none"
