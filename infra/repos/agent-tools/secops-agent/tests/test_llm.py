from types import SimpleNamespace

from secops.llm import LLM, triage_payload
from tests.test_agent_flow import finding


class FakeChat:
    def __init__(self, replies):
        self.replies = list(replies)

    def invoke(self, msgs):
        return SimpleNamespace(content=self.replies.pop(0), usage_metadata={"input_tokens": 10, "output_tokens": 5})


def test_json_fenced_and_retry():
    chat = FakeChat(["이건 JSON 아님", '```json\n[{"id": 0, "title": "t"}]\n```'])
    llm = LLM("ap-northeast-2", "apac.amazon.nova-2-lite-v1:0", "", client_factory=lambda m: chat)
    assert llm.ask_json("main", "sys", [{"id": 0}]) == [{"id": 0, "title": "t"}]


def test_disabled_returns_none():
    assert LLM("ap-northeast-2", "", "").ask_json("main", "s", {}) is None


def test_payload_has_no_internal_details():
    p = triage_payload([finding()])[0]
    assert "key" not in p and "references" not in p
    assert p["asset"] == "backend 앱 컨테이너 이미지"
