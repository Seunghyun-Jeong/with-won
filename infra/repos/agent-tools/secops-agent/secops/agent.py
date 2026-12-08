"""에이전트 본체 — 그래프 노드(검사·판단·MR·알림)와 Slack 결정·CI 감시

노드 순서 (graph.py 가 LangGraph 로 연결):
  collect → diff ─┬─(새 건 있음)→ triage → plan → open_mrs → guide → notify → close → finish
                  ├─(해결/재확인만)────────────────────────────────────────→ close → finish
                  └─(변화 없음)─────────────────────────────────────────────────────→ finish
"""
from __future__ import annotations

import datetime as dt
import logging
import uuid
from dataclasses import dataclass
from typing import Optional

from a3sbom.versions import compare

from . import metrics
from .fixers import CANDIDATE_FILES, Fix, plan_fixes
from .llm import SYSTEM_GUIDE, SYSTEM_TRIAGE, asset_role, fallback_triage, triage_payload
from .store import now_iso, parse_iso

log = logging.getLogger(__name__)

RANK = {"P1": 0, "P2": 1, "P3": 2, "P4": 3}
DECIDED = ("accepted", "rejected", "acknowledged", "resolved", "superseded", "needs_manual")
QUIET = ("rejected", "acknowledged", "guide_only", "dry_run", "needs_manual", "baseline")  # 이미 본(또는 기준선) 상태 → 우선순위가 오를 때만 다시 알림
LOUD = ("P1", "P2")      # 개별 알림·LLM 요약 대상
TRIAGE_BATCH = 20        # LLM 한 번에 보내는 건수 (응답이 잘리지 않게)


@dataclass
class Services:
    cfg: object
    store: object
    scanner: object
    llm: object
    gitlab: Optional[object]
    notifier: object


class SecopsAgent:
    def __init__(self, svc: Services):
        self.svc = svc
        self.cfg, self.store = svc.cfg, svc.store

    # =================================================================== 노드
    def collect(self, state: dict) -> dict:
        n, findings, assets = self.svc.scanner.scan()
        metrics.components.set(n)
        by = {p: sum(1 for f in findings if f["priority"] == p) for p in ("P1", "P2", "P3", "P4")}
        log.info("검사: 부품 %d개, 자산 %d개, 취약점 %d건 %s (trigger=%s)", n, len(assets), len(findings), by, state.get("trigger"))
        return {"findings": findings, "scanned_assets": sorted(assets)}

    def diff(self, state: dict) -> dict:
        current = {f["key"]: f for f in state["findings"]}
        scanned = set(state.get("scanned_assets", []))
        new, resolved, needs_manual = [], [], []
        with self.store.lock:
            # 상태가 비어 있으면 첫 실행 = 기준선: 이미 있던 취약점이 한꺼번에 '새 건'이 되므로 P1·P2 만 개별 알림
            baseline = not self.store.findings
            for key, f in current.items():
                rec = self.store.findings.get(key)
                if rec is None or rec.get("status") == "resolved":
                    new.append(dict(f, escalated=False))
                    continue
                # 이미 알린 건: 최신 정보(EPSS·KEV·우선순위)만 갱신
                was = rec.get("notified_priority", rec["priority"])
                for k in ("priority", "priority_reasons", "epss", "in_kev", "cvss_score", "fixed_version", "update_type", "auto_fix_candidate"):
                    rec[k] = f[k]
                if RANK[f["priority"]] < RANK[was] and rec.get("status") in QUIET:
                    new.append(dict(f, escalated=True))
            for key, rec in self.store.findings.items():
                if rec.get("status") != "resolved" and rec["asset"] in scanned and key not in current:
                    resolved.append(key)
            # 머지까지 했는데 그 뒤 올라온 새 SBOM 에 아직 남아 있으면 → 수동 조치 필요
            events = state.get("event_times") or {}
            for gid, g in self.store.groups.items():
                if g["status"] != "accepted" or g["asset"] not in events:
                    continue
                merged = parse_iso(g.get("merged_at"))
                ev = parse_iso(events[g["asset"]])
                if merged and ev and ev > merged and any(k in current for k in g["keys"]):
                    needs_manual.append(gid)
        log.info("변화: 새 %d · 해결 %d · 수동필요 %d%s", len(new), len(resolved), len(needs_manual), " (첫 실행 = 기준선)" if baseline else "")
        return {"new": new, "resolved": resolved, "needs_manual": needs_manual, "baseline": baseline}

    def triage(self, state: dict) -> dict:
        """P1·P2 만 LLM 요약 (20건씩 나눠서). P3·P4 는 공개 요약 그대로 → 비용·시간 절약"""
        new = state["new"]
        loud = [i for i, f in enumerate(new) if f["priority"] in LOUD]
        results: dict[int, dict] = {}
        for start in range(0, len(loud), TRIAGE_BATCH):
            idxs = loud[start:start + TRIAGE_BATCH]
            out = self.svc.llm.ask_json("main", SYSTEM_TRIAGE, triage_payload([new[i] for i in idxs]))
            if isinstance(out, list):
                for o in out:
                    if isinstance(o, dict) and isinstance(o.get("id"), int) and 0 <= o["id"] < len(idxs):
                        results[idxs[o["id"]]] = o
        enriched = []
        for i, f in enumerate(new):
            t = results.get(i)
            enriched.append(dict(f, triage={k: t.get(k, "") for k in ("title", "risk", "action")} if t else fallback_triage(f)))
        return {"new": enriched}

    def plan(self, state: dict) -> dict:
        """자산별로 묶고, 건마다 자동 수정(auto) / 안내(guide) 를 정한다"""
        by_asset: dict[str, list[dict]] = {}
        for f in state["new"]:
            by_asset.setdefault(f["asset"], []).append(f)
        current = {f["key"]: f for f in state["findings"]}
        groups: list[dict] = []
        with self.store.lock:
            for asset, items in by_asset.items():
                # 같은 자산의 아직 결정 안 된 묶음이 있으면 합쳐서 새로 (MR 충돌 방지)
                old = self.store.open_group_for_asset(asset)
                if old:
                    og = self.store.groups[old]
                    carried = [dict(self.store.findings[k], **{x: current[k][x] for x in ("priority", "fixed_version")})
                               for k in og["keys"] if k in current and k in self.store.findings
                               and k not in {i["key"] for i in items}]
                    items = carried + items
                    self._supersede(old)
                gid = f"{dt.datetime.now(dt.timezone.utc):%Y%m%d%H%M}-{uuid.uuid4().hex[:6]}"
                for f in items:
                    mode, reason = self._fix_mode(f)
                    f["fix_mode"], f["skip_reason"] = mode, reason
                quiet = state.get("baseline", False) and not any(f["priority"] in LOUD for f in items)
                groups.append({
                    "id": gid, "asset": asset, "keys": [f["key"] for f in items], "status": "baseline" if quiet else "new",
                    "created_at": now_iso(), "escalated": any(f.get("escalated") for f in items),
                    "_findings": sorted(items, key=lambda x: (RANK[x["priority"]], -(x.get("cvss_score") or 0))),
                })
        return {"groups": groups}

    def _fix_mode(self, f: dict) -> tuple[str, str]:
        if f.get("asset_kind") == "platform":
            return "guide", f"플랫폼 구성요소 → {f.get('update_via') or 'Terraform 변수'} 변경 후 apply"
        if not f.get("fixed_version"):
            return "guide", "수정 버전 없음 — 완화 조치 필요"
        if f["asset"] not in self.cfg.app_components:
            return "guide", "자동 수정 대상 저장소 아님"
        if not f.get("auto_fix_candidate"):
            return "guide", f"{f.get('update_type')} 업데이트 — 호환성 검토 필요"
        return "auto", ""

    def open_mrs(self, state: dict) -> dict:
        for g in state["groups"]:
            if g["status"] == "baseline":
                continue  # 기준선(P3·P4 만) → 알림·MR 없이 기록만
            auto = [f for f in g["_findings"] if f["fix_mode"] == "auto"]
            if not auto:
                g["status"] = "guide_only"
                continue
            if self.cfg.dry_run:
                g["status"] = "dry_run"
                continue
            if self.svc.gitlab is None:
                for f in auto:
                    f["fix_mode"], f["skip_reason"] = "guide", "GitLab 토큰 없음"
                g["status"] = "guide_only"
                continue
            try:
                self._open_mr(g, auto)
            except Exception as exc:
                metrics.mrs.labels("failed").inc()
                log.error("MR 생성 실패 (%s): %s", g["asset"], exc)
                for f in auto:
                    f["fix_mode"], f["skip_reason"] = "guide", "MR 생성 실패 — 로그 확인"
                g["status"] = "guide_only"
        return {"groups": state["groups"]}

    def _open_mr(self, g: dict, auto: list[dict]) -> None:
        gl = self.svc.gitlab
        comp_dir = self.cfg.app_components[g["asset"]]
        base = gl.default_branch()
        names = set(gl.list_dir(comp_dir, base))
        files = {n: (gl.read_file(f"{comp_dir}/{n}", base) if n in names else None) for n in CANDIDATE_FILES}

        # 같은 패키지에 취약점이 여러 개면 가장 높은 수정 버전 하나로
        best: dict[tuple, Fix] = {}
        owners: dict[tuple, list[dict]] = {}
        for f in auto:
            k = (f["ecosystem"], f["component"])
            reason = ",".join(f.get("cve_ids") or [f["vuln_id"]])
            cur = best.get(k)
            if cur is None or compare(f["ecosystem"], f["fixed_version"], cur.version) > 0:
                best[k] = Fix(f["component"], f["fixed_version"], reason, f["ecosystem"])
            owners.setdefault(k, []).append(f)
        for k, fx in best.items():
            fx.reason = ",".join(sorted({c for f in owners[k] for c in (f.get("cve_ids") or [f["vuln_id"]])}))

        plan = plan_fixes(comp_dir, files, list(best.values()))
        for fx, why in plan.skipped:
            for f in owners[(fx.ecosystem, fx.package)]:
                f["fix_mode"], f["skip_reason"] = "guide", why
        if not plan.changes:
            g["status"] = "guide_only"
            return

        cves = sorted({c for fx in plan.applied for c in fx.reason.split(",")})
        short = g["asset"].split("-")[-1]
        branch = f"a3-secops/{short}-{g['id']}"
        title = f"[a3-secops] {short}: {cves[0]}{f' 외 {len(cves) - 1}건' if len(cves) > 1 else ''} 보안 업데이트"
        lines = [
            "보안 에이전트가 만든 MR 입니다. **Slack 에서 Accept 를 누르면 자동 머지**됩니다 (직접 머지도 가능).",
            "",
            "| 우선순위 | 패키지 | 현재 | 수정 | 취약점 |",
            "|---|---|---|---|---|",
        ]
        for fx in plan.applied:
            fs = owners[(fx.ecosystem, fx.package)]
            prio = min((f["priority"] for f in fs), key=RANK.get)
            lines.append(f"| {prio} | `{fx.package}` | `{fs[0]['current_version']}` | `{fx.version}` | {fx.reason} |")
        lines += ["", "변경 파일: " + ", ".join(f"`{c.path}`" for c in plan.changes),
                  "", "머지 후: CI 빌드 → 새 SBOM 업로드 → 에이전트 재검사로 해결 확인 → ArgoCD·Rollouts 카나리 배포"]
        gl.commit_to_new_branch(branch, base, title, {c.path: c.content for c in plan.changes})
        mr = gl.create_mr(branch, base, title, "\n".join(lines), ["security", "a3-secops"])
        metrics.mrs.labels("created").inc()
        g.update(status="mr_open", mr_iid=mr["iid"], mr_url=mr["web_url"], branch=branch,
                 changed_files=[c.path for c in plan.changes])

    def guide(self, state: dict) -> dict:
        """사람 손이 필요한 건(자동 수정 불가) 또는 P1·P2 묶음 → sub 모델로 조치 절차"""
        for g in state["groups"]:
            fs = g["_findings"]
            if g["status"] == "baseline":
                continue
            if not any(f["fix_mode"] == "guide" for f in fs) and not any(f["priority"] in LOUD for f in fs):
                continue
            payload = {
                "asset": asset_role(fs[0]),
                "auto_fix_mr": {"files": g.get("changed_files", []), "status": g["status"]} if g.get("mr_iid") else None,
                "findings": [
                    {
                        "package": f["component"], "ecosystem": f.get("ecosystem"), "current": f["current_version"],
                        "fixed": f.get("fixed_version"), "cves": f.get("cve_ids"), "priority": f["priority"],
                        "how": "자동 수정 MR 포함" if f["fix_mode"] == "auto" else f.get("skip_reason"),
                        "update_via": f.get("update_via"),
                    }
                    for f in fs[:10]
                ],
                "facts": [
                    "앱 이미지 부품은 앱 저장소의 빌드 파일 수정 → MR → CI → ArgoCD 로 반영된다",
                    "플랫폼 부품은 update_via 에 적힌 Terraform 변수를 바꾸고 ./scripts/infra.sh up 으로 반영한다",
                    "배포는 Argo Rollouts 카나리(10→30→60→100%)이고 5xx 가 늘면 자동 롤백된다",
                    "반영 후 CI 가 새 SBOM 을 올리면 에이전트가 자동으로 재검사한다",
                ],
            }
            out = self.svc.llm.ask_json("sub", SYSTEM_GUIDE, payload)
            if isinstance(out, dict) and out.get("steps"):
                g["guide"] = {k: out.get(k) for k in ("steps", "verify", "rollback", "caution")}
            else:
                g["guide"] = self._fallback_guide(fs)
        return {"groups": state["groups"]}

    @staticmethod
    def _fallback_guide(fs: list[dict]) -> dict:
        steps = []
        for f in fs[:5]:
            if f.get("asset_kind") == "platform":
                steps.append(f"{f['component']}: {f.get('update_via') or 'Terraform 변수'} 를 {f.get('fixed_version') or '수정 버전'} 이상으로 바꾸고 ./scripts/infra.sh up")
            elif f["fix_mode"] == "guide":
                steps.append(f"{f['component']} {f['current_version']} → {f.get('fixed_version') or '수정 버전 확인'} ({f.get('skip_reason')})")
        return {"steps": steps or ["수정 MR 의 CI 결과 확인 후 Accept"], "verify": "반영 후 Slack 스레드의 '해결 확인' 또는 Grafana 'A3 보안' 대시보드",
                "rollback": "MR revert 또는 Argo Rollouts abort", "caution": ""}

    def notify(self, state: dict) -> dict:
        n = self.svc.notifier
        with self.store.lock:
            for g in state["groups"]:
                fs = g.pop("_findings")
                for f in fs:
                    prev = self.store.findings.get(f["key"]) or {}
                    rec = dict(f)
                    rec.update(status=g["status"], group=g["id"], notified_priority=f["priority"],
                               first_seen=prev.get("first_seen") if prev.get("status") != "resolved" and prev.get("first_seen") else now_iso())
                    rec.pop("escalated", None)
                    self.store.findings[f["key"]] = rec
                    if not f.get("escalated"):
                        metrics.findings_detected.labels(f["priority"]).inc()
                self.store.groups[g["id"]] = g
                if g["status"] != "baseline":
                    g["slack_ts"] = n.post_group(g, fs)
            if state.get("baseline"):
                allf = [f for f in state["findings"]]
                cnt = {p: sum(1 for f in allf if f["priority"] == p) for p in ("P1", "P2", "P3", "P4")}
                assets = len({f["asset"] for f in allf})
                n.post_text(
                    f"📋 *보안 에이전트 첫 검사 (기준선)* — 자산 {assets}개에서 취약점 {len(allf)}건\n"
                    f"🔴 P1 {cnt['P1']} · 🟠 P2 {cnt['P2']} · 🟡 P3 {cnt['P3']} · 🔵 P4 {cnt['P4']}\n"
                    "P1·P2 는 자산별로 따로 알렸고, P3·P4 는 기록만 했습니다 (우선순위가 오르면 알림). "
                    + (f"전체 목록: <{self.cfg.grafana_url}|대시보드>" if self.cfg.grafana_url else "전체 목록: Grafana 'A3 보안'")
                )
        return {}

    def close(self, state: dict) -> dict:
        n = self.svc.notifier
        touched: set[str] = set()
        with self.store.lock:
            now = dt.datetime.now(dt.timezone.utc)
            for key in state.get("resolved", []):
                rec = self.store.findings[key]
                rec["status"], rec["resolved_at"] = "resolved", now_iso()
                metrics.findings_resolved.labels(rec["priority"]).inc()
                first = parse_iso(rec.get("first_seen"))
                if first:
                    metrics.time_to_resolve.observe((now - first).total_seconds())
                if rec.get("group"):
                    touched.add(rec["group"])
            for gid in touched:
                g = self.store.groups.get(gid)
                if not g or g["status"] in ("resolved", "superseded"):
                    continue
                if all(self.store.findings.get(k, {}).get("status") == "resolved" for k in g["keys"]):
                    g["status"], g["resolved_at"] = "resolved", now_iso()
                    n.update_group(g, self._group_findings(g))
                    n.reply(g, "🎉 해결 확인 — 새 SBOM(또는 자산 목록)에서 사라졌습니다.")
            for gid in state.get("needs_manual", []):
                g = self.store.set_group_status(gid, "needs_manual")
                n.update_group(g, self._group_findings(g))
                n.reply(g, "⚠️ 머지·재빌드 후에도 새 SBOM 에 남아 있습니다. 베이스 이미지 상류에 아직 패치가 없거나 다른 경로로 들어온 의존성입니다 → 조치 안내 참고")
        return {}

    def finish(self, state: dict) -> dict:
        with self.store.lock:
            self.store.data["last_runs"][state.get("trigger", "manual")] = now_iso()
            metrics.refresh_open(self.store.findings)
        self.store.save()
        return {}

    # =================================================================== 사람 결정 (Slack 버튼)
    def decide(self, gid: str, user: str, decision: str) -> tuple[bool, str]:
        if user not in self.cfg.approvers:
            metrics.decisions.labels("denied").inc()
            log.warning("승인 권한 없는 사용자 %s 가 %s 시도 (group %s)", user, decision, gid)
            return False, "⛔ 승인 권한이 없습니다. (보안 에이전트 승인자 목록에 없음)"
        n, gl = self.svc.notifier, self.svc.gitlab
        with self.store.lock:
            g = self.store.group(gid)
            if not g:
                return False, "이미 처리됐거나 없는 알림입니다."
            st = g["status"]
            if decision == "accept":
                if st != "ready" or not g.get("mr_iid") or gl is None:
                    return False, f"지금 상태({st})에서는 Accept 할 수 없습니다."
                info = gl.mr_status(g["mr_iid"])
                if info["state"] != "opened" or info["pipeline"] != "success" or not info["mergeable"]:
                    self.store.set_group_status(gid, "mr_open" if info["pipeline"] in ("running", "pending", "created") else st)
                    return False, f"머지 불가: MR {info['state']}, CI {info['pipeline']}, {info['merge_detail']}"
                gl.merge(g["mr_iid"], sha=info["sha"])
                gl.comment(g["mr_iid"], f"Slack 에서 승인되어 보안 에이전트가 머지했습니다 (승인자 Slack ID: {user}).")
                g = self.store.set_group_status(gid, "accepted", decided_by=user, decided_at=now_iso(), merged_at=now_iso())
                metrics.decisions.labels("accept").inc()
                metrics.mrs.labels("merged").inc()
                n.update_group(g, self._group_findings(g))
                n.reply(g, f"✅ <@{user}> 승인 → MR !{g['mr_iid']} 머지. CI 빌드 → ArgoCD → 카나리 배포가 진행되고, 새 SBOM 이 올라오면 해결 여부를 알려드립니다.")
                msg = "머지했습니다. 배포·해결 확인은 스레드로 알려드립니다."
            elif decision == "reject":
                if st in DECIDED:
                    return False, f"이미 결정된 건입니다 ({st})."
                if g.get("mr_iid") and gl is not None:
                    gl.close(g["mr_iid"])
                    gl.delete_branch(g.get("branch", ""))
                g = self.store.set_group_status(gid, "rejected", decided_by=user, decided_at=now_iso())
                metrics.decisions.labels("reject").inc()
                n.update_group(g, self._group_findings(g))
                n.reply(g, f"⏸ <@{user}> 보류 — MR 을 닫았습니다. 우선순위가 오르면 다시 알립니다.")
                msg = "보류 처리했습니다."
            elif decision == "ack":
                if st not in ("guide_only", "needs_manual", "dry_run"):
                    return False, f"지금 상태({st})에서는 '확인함' 이 필요 없습니다."
                g = self.store.set_group_status(gid, "acknowledged", decided_by=user, decided_at=now_iso())
                metrics.decisions.labels("ack").inc()
                n.update_group(g, self._group_findings(g))
                msg = "확인 처리했습니다. 조치 후 새 SBOM 에서 사라지면 해결로 알려드립니다."
            else:
                return False, "알 수 없는 동작"
            metrics.refresh_open(self.store.findings)
        self.store.save()
        return True, msg

    # =================================================================== MR CI 감시 (1분마다)
    def watch_pipelines(self) -> int:
        gl, n = self.svc.gitlab, self.svc.notifier
        if gl is None:
            return 0
        changed = 0
        with self.store.lock:
            for gid, g in list(self.store.groups.items()):
                if g["status"] not in ("mr_open", "ready", "ci_failed") or not g.get("mr_iid"):
                    continue
                try:
                    info = gl.mr_status(g["mr_iid"])
                except Exception as exc:
                    log.warning("MR !%s 상태 조회 실패: %s", g["mr_iid"], exc)
                    continue
                new = g["status"]
                if info["state"] == "merged":
                    new = "accepted"
                    g.setdefault("merged_at", now_iso())
                elif info["state"] == "closed":
                    new = "rejected"
                elif info["pipeline"] == "success" and info["mergeable"]:
                    new = "ready"
                elif info["pipeline"] in ("failed", "canceled"):
                    new = "ci_failed"
                elif info["pipeline"] in ("running", "pending", "created"):
                    new = "mr_open"
                if new != g["status"]:
                    g = self.store.set_group_status(gid, new)
                    changed += 1
                    n.update_group(g, self._group_findings(g))
                    note = {
                        "ready": "✅ 수정 MR 의 CI 통과 — 이제 Accept 할 수 있습니다.",
                        "ci_failed": "❌ 수정 MR 의 CI 실패 — 버전만 올려서는 빌드/테스트가 안 됩니다. 코드 수정이 필요합니다.",
                        "accepted": "GitLab 에서 직접 머지됨 — 새 SBOM 으로 해결 여부를 확인합니다.",
                        "rejected": "GitLab 에서 MR 이 닫힘 — 보류로 처리합니다.",
                    }.get(new)
                    if note:
                        n.reply(g, note)
            if changed:
                metrics.refresh_open(self.store.findings)
        if changed:
            self.store.save()
        return changed

    def _group_findings(self, g: dict) -> list[dict]:
        fs = [self.store.findings[k] for k in g["keys"] if k in self.store.findings]
        return sorted(fs, key=lambda x: (RANK[x["priority"]], -(x.get("cvss_score") or 0)))

    def _supersede(self, gid: str) -> None:
        g = self.store.set_group_status(gid, "superseded")
        if g.get("mr_iid") and self.svc.gitlab is not None:
            try:
                self.svc.gitlab.close(g["mr_iid"])
                self.svc.gitlab.delete_branch(g.get("branch", ""))
            except Exception as exc:
                log.warning("이전 MR 닫기 실패: %s", exc)
        self.svc.notifier.update_group(g, self._group_findings(g))
