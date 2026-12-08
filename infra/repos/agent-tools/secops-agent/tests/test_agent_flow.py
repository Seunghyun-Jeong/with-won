"""그래프 전체 흐름 — 가짜 스캐너·LLM·GitLab·Slack 으로
새 취약점 → MR → CI 통과 → Accept(권한 확인) → 머지 → 새 SBOM 에서 사라짐 → 해결"""
import copy

from secops.agent import SecopsAgent, Services
from secops.config import Config
from secops.graph import build_graph, run_once
from secops.main import parse_s3_events
from secops.slack import ACTION_ACCEPT, group_blocks
from secops.store import Store

POM = "<project>\n  <dependencies>\n    <dependency>\n      <groupId>x</groupId>\n      <artifactId>y</artifactId>\n    </dependency>\n  </dependencies>\n</project>\n"


def finding(asset="a3-dev-relief-backend", comp="org.yaml:snakeyaml", prio="P2", kind="app-image", fixed="2.2", auto=True, vid="GHSA-1"):
    return {
        "key": f"{asset}|Maven|{comp}|{vid}", "vuln_id": vid, "cve_ids": ["CVE-2026-1111"], "summary": "RCE via yaml",
        "asset": asset, "asset_kind": kind, "owner": "backend", "exposure": "internet", "component": comp,
        "ecosystem": "Maven", "current_version": "1.33", "fixed_version": fixed, "update_type": "minor",
        "update_via": None, "cvss_score": 8.1, "in_kev": False, "epss": 0.02, "priority": prio,
        "priority_reasons": ["CVSS 8.1"], "auto_fix_candidate": auto, "references": [],
    }


class FakeScanner:
    def __init__(self):
        self.findings = []

    def scan(self):
        return 100, copy.deepcopy(self.findings), {"a3-dev-relief-backend", "istio"}


class FakeLLM:
    def __init__(self):
        self.calls = []

    def ask_json(self, which, system, payload):
        self.calls.append((which, payload))
        if which == "main":
            return [{"id": p["id"], "title": f"제목{p['id']}", "risk": "위험", "action": "업데이트"} for p in payload]
        return {"steps": ["a", "b", "c"], "verify": "v", "rollback": "r", "caution": ""}


class FakeGitLab:
    def __init__(self):
        self.commits, self.mrs, self.merged, self.closed = [], {}, [], []
        self.pipeline = "running"

    def default_branch(self):
        return "main"

    def list_dir(self, path, ref):
        return ["pom.xml", "Dockerfile"]

    def read_file(self, path, ref):
        return POM if path.endswith("pom.xml") else "FROM eclipse-temurin:21-jre\n"

    def commit_to_new_branch(self, branch, base, message, changes):
        self.commits.append((branch, changes))
        return "sha1"

    def create_mr(self, source, target, title, description, labels):
        iid = len(self.mrs) + 1
        self.mrs[iid] = {"title": title, "description": description}
        return {"iid": iid, "web_url": f"http://gitlab/mr/{iid}"}

    def mr_status(self, iid):
        st = "merged" if iid in self.merged else ("closed" if iid in self.closed else "opened")
        return {"state": st, "pipeline": self.pipeline, "mergeable": self.pipeline == "success", "merge_detail": "mergeable", "sha": "sha1", "web_url": ""}

    def merge(self, iid, sha=None):
        self.merged.append(iid)
        return {"state": "merged"}

    def close(self, iid):
        self.closed.append(iid)

    def comment(self, iid, body):
        pass

    def delete_branch(self, b):
        pass


class FakeNotifier:
    def __init__(self):
        self.posts, self.updates, self.replies, self.texts = [], [], [], []

    def post_text(self, text):
        self.texts.append(text)

    def post_group(self, g, fs):
        self.posts.append((dict(g), fs))
        return f"ts{len(self.posts)}"

    def update_group(self, g, fs):
        self.updates.append(dict(g))

    def reply(self, g, text):
        self.replies.append(text)


def make(tmp_path, dry_run=False, approvers=("UJIN",), primed=True):
    cfg = Config(app_components={"a3-dev-relief-backend": "backend"}, dry_run=dry_run, approvers=frozenset(approvers))
    store = Store(path=str(tmp_path / "state.json")).load()
    if primed:  # 기준선 이후 상황 (이미 한 번 돌았음)
        store.findings["old|x|y|z"] = dict(finding(asset="gone"), key="old|x|y|z", status="resolved")
    svc = Services(cfg=cfg, store=store, scanner=FakeScanner(),
                   llm=FakeLLM(), gitlab=FakeGitLab(), notifier=FakeNotifier())
    agent = SecopsAgent(svc)
    return svc, agent, build_graph(agent)


def test_full_accept_flow(tmp_path):
    svc, agent, graph = make(tmp_path)
    svc.scanner.findings = [finding(), finding(comp="istio.io/istio", asset="istio", kind="platform", prio="P1", auto=False, vid="GHSA-2")]

    run_once(graph, "startup")
    posts = svc.notifier.posts
    assert len(posts) == 2  # 자산별 메시지
    app_group = next(g for g, _ in posts if g["asset"] == "a3-dev-relief-backend")
    plat_group = next(g for g, _ in posts if g["asset"] == "istio")
    assert app_group["status"] == "mr_open" and app_group["mr_iid"] == 1
    assert plat_group["status"] == "guide_only" and plat_group["guide"]["steps"]
    branch, changes = svc.gitlab.commits[0]
    assert "backend/pom.xml" in changes and "snakeyaml" in changes["backend/pom.xml"]

    # 같은 결과로 다시 검사 → 중복 알림 없음
    run_once(graph, "schedule")
    assert len(svc.notifier.posts) == 2

    # CI 진행 중 Accept → 거부
    gid = app_group["id"]
    ok, msg = agent.decide(gid, "UJIN", "accept")
    assert not ok

    # CI 통과 → ready → 권한 없는 사람 거부 → 승인자 Accept → 머지
    svc.gitlab.pipeline = "success"
    assert agent.watch_pipelines() == 1
    assert svc.store.group(gid)["status"] == "ready"
    ok, msg = agent.decide(gid, "UOTHER", "accept")
    assert not ok and "권한" in msg
    ok, msg = agent.decide(gid, "UJIN", "accept")
    assert ok and svc.gitlab.merged == [1]
    assert svc.store.group(gid)["status"] == "accepted"

    # 머지 후 새 SBOM 에서 사라짐 → 해결
    svc.scanner.findings = [f for f in svc.scanner.findings if f["asset"] == "istio"]
    run_once(graph, "sbom", {"a3-dev-relief-backend": "2099-01-01T00:00:00+00:00"})
    assert svc.store.group(gid)["status"] == "resolved"
    assert any("해결 확인" in r for r in svc.notifier.replies)


def test_needs_manual_when_still_present_after_merge(tmp_path):
    svc, agent, graph = make(tmp_path)
    svc.scanner.findings = [finding()]
    run_once(graph, "startup")
    gid = svc.notifier.posts[0][0]["id"]
    svc.gitlab.pipeline = "success"
    agent.watch_pipelines()
    agent.decide(gid, "UJIN", "accept")
    run_once(graph, "sbom", {"a3-dev-relief-backend": "2099-01-01T00:00:00+00:00"})
    assert svc.store.group(gid)["status"] == "needs_manual"


def test_reject_then_escalation_realerts(tmp_path):
    svc, agent, graph = make(tmp_path)
    svc.scanner.findings = [finding(prio="P3")]
    run_once(graph, "startup")
    gid = svc.notifier.posts[0][0]["id"]
    ok, _ = agent.decide(gid, "UJIN", "reject")
    assert ok and svc.gitlab.closed == [1]
    run_once(graph, "schedule")
    assert len(svc.notifier.posts) == 1  # 보류한 건은 다시 안 알림
    svc.scanner.findings = [finding(prio="P1")]  # KEV 등재 등으로 우선순위 상승
    run_once(graph, "schedule")
    assert len(svc.notifier.posts) == 2 and svc.notifier.posts[1][0]["escalated"]


def test_dry_run_no_mr(tmp_path):
    svc, agent, graph = make(tmp_path, dry_run=True)
    svc.scanner.findings = [finding()]
    run_once(graph, "startup")
    assert svc.notifier.posts[0][0]["status"] == "dry_run"
    assert svc.gitlab.commits == []


def test_new_finding_merges_into_open_group(tmp_path):
    svc, agent, graph = make(tmp_path)
    svc.scanner.findings = [finding()]
    run_once(graph, "startup")
    first = svc.notifier.posts[0][0]["id"]
    svc.scanner.findings.append(finding(comp="io.netty:netty-codec", vid="GHSA-9", fixed="4.1.120.Final"))
    run_once(graph, "schedule")
    assert svc.store.group(first)["status"] == "superseded" and svc.gitlab.closed == [1]
    second, fs = svc.notifier.posts[1]
    assert len(fs) == 2 and second["mr_iid"] == 2


def test_blocks_buttons_by_status():
    g = {"id": "g1", "asset": "a3-dev-relief-backend", "status": "ready", "mr_url": "u", "mr_iid": 3}
    blocks = group_blocks(g, [dict(finding(), triage={"title": "t", "risk": "r", "action": "a"}, fix_mode="auto")])
    actions = [b for b in blocks if b["type"] == "actions"][0]["elements"]
    assert actions[0]["action_id"] == ACTION_ACCEPT and "confirm" in actions[0]
    g["status"] = "mr_open"
    blocks = group_blocks(g, [finding()])
    ids = [e["action_id"] for b in blocks if b["type"] == "actions" for e in b["elements"]]
    assert ACTION_ACCEPT not in ids


def test_parse_s3_events():
    body = '{"Records":[{"eventTime":"2026-12-01T00:00:00Z","s3":{"object":{"key":"apps/a3-dev-relief-backend/latest.cdx.json"}}},' \
           '{"s3":{"object":{"key":"apps/x/abc123.cdx.json"}}}]}'
    assert parse_s3_events(body) == {"a3-dev-relief-backend": "2026-12-01T00:00:00Z"}
    assert parse_s3_events('{"Event":"s3:TestEvent"}') == {}


def test_first_run_baseline_only_p1_p2(tmp_path):
    svc, agent, graph = make(tmp_path, primed=False)
    svc.scanner.findings = [finding(prio="P1"), finding(asset="istio", kind="platform", prio="P4", auto=False, vid="GHSA-7"),
                            finding(asset="istio", kind="platform", prio="P3", auto=False, vid="GHSA-8")]
    run_once(graph, "startup")
    assert [g["asset"] for g, _ in svc.notifier.posts] == ["a3-dev-relief-backend"]
    assert len(svc.notifier.texts) == 1 and "기준선" in svc.notifier.texts[0]
    quiet = [g for g in svc.store.groups.values() if g["asset"] == "istio"][0]
    assert quiet["status"] == "baseline" and not quiet.get("mr_iid")
    # LLM 요약은 P1·P2 만
    main_calls = [p for w, p in svc.llm.calls if w == "main"]
    assert sum(len(p) for p in main_calls) == 1
    # 기준선 건이 P2 로 오르면 개별 알림
    svc.scanner.findings[1] = finding(asset="istio", kind="platform", prio="P2", auto=False, vid="GHSA-7")
    run_once(graph, "schedule")
    assert svc.notifier.posts[-1][0]["asset"] == "istio" and svc.notifier.posts[-1][0]["escalated"]


def test_triage_batches(tmp_path):
    svc, agent, graph = make(tmp_path)
    svc.scanner.findings = [finding(prio="P2", vid=f"GHSA-{i}") for i in range(45)]
    run_once(graph, "schedule")
    sizes = [len(p) for w, p in svc.llm.calls if w == "main"]
    assert sizes == [20, 20, 5]
