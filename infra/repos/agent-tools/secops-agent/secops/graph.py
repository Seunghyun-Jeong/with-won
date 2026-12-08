"""LangGraph — 검사 1회 = 그래프 1번 실행

  START → collect → diff ─┬→ triage → plan → open_mrs → guide → notify → close → finish → END
                          ├→ close → finish            (해결·수동필요만 있을 때)
                          └→ finish                    (변화 없음)

LLM 이 들어가는 노드: triage(main 모델: 요약·위험), guide(sub 모델: 조치 절차)
나머지는 규칙 기반 (버전 비교·우선순위·파일 수정·MR) → 결과가 매번 같고 검증 가능
"""
from __future__ import annotations

import operator
from typing import Annotated, Any, Optional, TypedDict

from langgraph.graph import END, START, StateGraph

from .agent import SecopsAgent


class ScanState(TypedDict, total=False):
    trigger: str                          # startup | schedule | sbom | manual
    event_times: dict[str, str]           # sbom 트리거: 자산 → S3 업로드 시각
    findings: list[dict]                  # 이번 검사 결과 전체
    scanned_assets: list[str]
    new: list[dict]                       # 새로 알릴 것 (우선순위 상승 포함)
    resolved: list[str]                   # 사라진 finding key
    needs_manual: list[str]               # 머지했는데 남은 group id
    baseline: bool                        # 첫 실행(상태 비어 있음) → P1·P2 만 개별 알림
    groups: list[dict]                    # 이번에 만든 알림 묶음
    errors: Annotated[list[str], operator.add]


def _route(state: ScanState) -> str:
    if state.get("new"):
        return "triage"
    if state.get("resolved") or state.get("needs_manual"):
        return "close"
    return "finish"


def build_graph(agent: SecopsAgent):
    g = StateGraph(ScanState)
    g.add_node("collect", agent.collect)
    g.add_node("diff", agent.diff)
    g.add_node("triage", agent.triage)
    g.add_node("plan", agent.plan)
    g.add_node("open_mrs", agent.open_mrs)
    g.add_node("guide", agent.guide)
    g.add_node("notify", agent.notify)
    g.add_node("close", agent.close)
    g.add_node("finish", agent.finish)

    g.add_edge(START, "collect")
    g.add_edge("collect", "diff")
    g.add_conditional_edges("diff", _route, {"triage": "triage", "close": "close", "finish": "finish"})
    g.add_edge("triage", "plan")
    g.add_edge("plan", "open_mrs")
    g.add_edge("open_mrs", "guide")
    g.add_edge("guide", "notify")
    g.add_edge("notify", "close")
    g.add_edge("close", "finish")
    g.add_edge("finish", END)
    return g.compile()


def run_once(graph, trigger: str, event_times: Optional[dict[str, str]] = None) -> dict[str, Any]:
    return graph.invoke({"trigger": trigger, "event_times": event_times or {}, "errors": []})
