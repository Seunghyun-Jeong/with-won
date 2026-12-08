"""LLM (Bedrock Converse) — 요약·위험 설명(main), 조치 절차(sub)

보내는 것: 취약점 공개 정보(OSV 요약·CVE·CVSS·KEV·EPSS) + 패키지 이름·버전 + 자산 '역할'(backend 앱 등)
보내지 않는 것: SBOM 원본, 내부 주소·계정·토큰, 소스 코드
LLM 이 실패해도 에이전트는 멈추지 않는다 → 규칙 기반 기본 문구로 알림 (fallback)
"""
from __future__ import annotations

import json
import logging
import re
from typing import Any, Optional

from . import metrics

log = logging.getLogger(__name__)

SYSTEM_TRIAGE = """너는 은행 내부 DevSecOps 팀의 보안 분석가다. 오픈소스 취약점 목록을 받아 운영자가 30초 안에 이해하도록 한국어로 정리한다.
규칙:
- 입력에 없는 사실(공격 사례, 버전, 영향)을 지어내지 않는다. 모르면 "공개 정보로는 확인 어려움"이라고 쓴다.
- CVE 번호, 패키지 이름, 버전은 원문 그대로 쓴다.
- exposure=internet 이면 외부 노출 서비스라는 점, in_kev=true 면 실제 공격에 쓰이는 중이라는 점을 반영한다.
- 출력은 JSON 배열만. 다른 문장, 코드블록 표시 금지.
형식: [{"id": <입력 id>, "title": "40자 이내 제목", "risk": "무엇이 위험하고 우리 환경에 어떤 영향인지 2문장", "action": "권장 조치 1문장"}]"""

SYSTEM_GUIDE = """너는 은행 내부 플랫폼 팀의 시니어 SRE 다. 취약점 조치 절차를 한국어로, 실제로 따라 할 수 있게 쓴다.
환경: AWS EKS + ArgoCD(GitOps) + Argo Rollouts(카나리) + Terraform(infra.sh). 앱은 GitLab CI 가 빌드한다.
규칙:
- 입력의 '수정 방법' 사실을 그대로 따른다. 없는 명령어·옵션을 지어내지 않는다.
- 단계는 3~6개, 각 1문장. 확인 방법과 되돌리는 방법을 꼭 넣는다.
- 출력은 JSON 객체만. 형식: {"steps": ["..."], "verify": "...", "rollback": "...", "caution": "주의점 1문장 또는 빈 문자열"}"""


def _extract_json(text: str) -> Any:
    t = text.strip()
    t = re.sub(r"^```(?:json)?\s*|\s*```$", "", t)
    try:
        return json.loads(t)
    except json.JSONDecodeError:
        m = re.search(r"(\[.*\]|\{.*\})", t, re.S)
        if not m:
            raise
        return json.loads(m.group(1))


class LLM:
    """Bedrock Converse 래퍼. model id 는 추론 프로필 (apac./global. 접두사 포함)"""

    def __init__(self, region: str, main_model: str, sub_model: str, client_factory=None):
        self.region = region
        self.models = {"main": main_model, "sub": sub_model or main_model}
        self._clients: dict[str, Any] = {}
        self._factory = client_factory or self._default_factory

    def _default_factory(self, model_id: str):
        from langchain_aws import ChatBedrockConverse

        return ChatBedrockConverse(model=model_id, region_name=self.region, temperature=0.2, max_tokens=4000)

    @property
    def enabled(self) -> bool:
        return bool(self.models["main"])

    def _client(self, which: str):
        mid = self.models[which]
        if mid not in self._clients:
            self._clients[mid] = self._factory(mid)
        return self._clients[mid]

    def ask_json(self, which: str, system: str, payload: Any) -> Optional[Any]:
        if not self.enabled:
            return None
        mid = self.models[which]
        user = json.dumps(payload, ensure_ascii=False)
        for attempt in range(2):
            try:
                msg = self._client(which).invoke([("system", system), ("human", user)])
                usage = getattr(msg, "usage_metadata", None) or {}
                metrics.llm_tokens.labels(mid, "input").inc(usage.get("input_tokens", 0))
                metrics.llm_tokens.labels(mid, "output").inc(usage.get("output_tokens", 0))
                content = msg.content if isinstance(msg.content, str) else "".join(
                    c.get("text", "") for c in msg.content if isinstance(c, dict)
                )
                out = _extract_json(content)
                metrics.llm_calls.labels(mid, "ok").inc()
                return out
            except Exception as exc:  # 형식 오류면 한 번 더, 그래도 안 되면 기본 문구
                metrics.llm_calls.labels(mid, "error").inc()
                log.warning("LLM %s 실패 (%s/2): %s", mid, attempt + 1, exc)
        return None


# ---------------------------------------------------------------------------- 입력 만들기 (보낼 것만 골라서)
def asset_role(f: dict) -> str:
    if f.get("asset_kind") == "platform":
        return f"플랫폼 구성요소 {f['asset']}"
    return f"{f.get('owner') or '앱'} 앱 컨테이너 이미지"


def triage_payload(findings: list[dict]) -> list[dict]:
    return [
        {
            "id": i,
            "vuln": f["vuln_id"],
            "cves": f.get("cve_ids", []),
            "summary": (f.get("summary") or "")[:400],
            "package": f["component"],
            "ecosystem": f.get("ecosystem"),
            "current": f["current_version"],
            "fixed": f.get("fixed_version"),
            "cvss": f.get("cvss_score"),
            "in_kev": f.get("in_kev"),
            "epss": f.get("epss"),
            "asset": asset_role(f),
            "exposure": f.get("exposure"),
            "priority": f["priority"],
        }
        for i, f in enumerate(findings)
    ]


def fallback_triage(f: dict) -> dict:
    cves = ", ".join(f.get("cve_ids") or [f["vuln_id"]])
    fixed = f.get("fixed_version")
    return {
        "title": f"{f['component']} 취약점 ({cves})"[:60],
        "risk": (f.get("summary") or "공개 요약 없음")[:200],
        "action": f"{f['component']} 를 {fixed} 이상으로 업데이트" if fixed else "수정 버전 없음 — 완화 조치 검토",
    }
