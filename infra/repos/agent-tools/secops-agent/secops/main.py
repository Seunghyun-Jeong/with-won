"""실행 진입점 — python -m secops

스레드 3개
  worker : SQS(SBOM 업로드) 롱 폴링 + 주기 검사 + MR CI 감시 (그래프 실행은 여기서만 → 순서대로 하나씩)
  slack  : Socket Mode — 버튼 클릭 수신 (에이전트가 Slack 으로 연결, 인그레스 불필요)
  http   : /metrics (Prometheus), /healthz (worker 가 15분 넘게 멈추면 실패 → 쿠버네티스가 재시작)
"""
from __future__ import annotations

import json
import logging
import os
import signal
import threading
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from prometheus_client import CONTENT_TYPE_LATEST, generate_latest

from . import metrics
from .agent import SecopsAgent, Services
from .config import load_config
from .graph import build_graph, run_once
from .llm import LLM
from .scanner import Scanner
from .slack import Notifier, build_bolt_app
from .store import Store, now_iso

log = logging.getLogger("secops")
_heartbeat = {"t": time.time()}
_stop = threading.Event()


def _serve_http(port: int) -> None:
    class H(BaseHTTPRequestHandler):
        def do_GET(self):  # noqa: N802
            if self.path.startswith("/metrics"):
                body, ctype, code = generate_latest(metrics.REGISTRY), CONTENT_TYPE_LATEST, 200
            elif self.path.startswith("/healthz"):
                ok = time.time() - _heartbeat["t"] < 900  # 검사 1회가 길어도(외부 API) 15분 안에는 돌아온다
                body, ctype, code = (b"ok" if ok else b"worker stalled"), "text/plain", (200 if ok else 503)
            else:
                body, ctype, code = b"not found", "text/plain", 404
            self.send_response(code)
            self.send_header("Content-Type", ctype)
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *a):
            return

    ThreadingHTTPServer(("0.0.0.0", port), H).serve_forever()


def parse_s3_events(body: str) -> dict[str, str]:
    """S3 이벤트 메시지 → {자산 이름: 업로드 시각}. 테스트 이벤트(s3:TestEvent)는 무시"""
    out: dict[str, str] = {}
    try:
        msg = json.loads(body)
    except json.JSONDecodeError:
        return out
    for rec in msg.get("Records", []) or []:
        key = urllib.parse.unquote_plus(rec.get("s3", {}).get("object", {}).get("key", ""))
        parts = key.split("/")
        if len(parts) >= 3 and parts[0] == "apps" and parts[-1] == "latest.cdx.json":
            out[parts[-2]] = rec.get("eventTime") or now_iso()
    return out


def _run(graph, trigger: str, event_times=None) -> None:
    try:
        run_once(graph, trigger, event_times)
        metrics.runs.labels(trigger, "ok").inc()
        metrics.last_run.labels(trigger, "ok").set(time.time())
    except Exception:
        metrics.runs.labels(trigger, "error").inc()
        metrics.last_run.labels(trigger, "error").set(time.time())
        log.exception("검사 실패 (trigger=%s)", trigger)


def worker(cfg, graph, agent, sqs) -> None:
    interval = max(5, cfg.scan_interval_minutes) * 60
    next_scan = time.time() + interval
    next_watch = 0.0
    _run(graph, "startup")
    while not _stop.is_set():
        _heartbeat["t"] = time.time()
        if sqs is not None and cfg.queue_url:
            try:
                attrs = sqs.get_queue_attributes(QueueUrl=cfg.queue_url, AttributeNames=["ApproximateNumberOfMessages"])
                metrics.queue_messages.set(int(attrs["Attributes"]["ApproximateNumberOfMessages"]))
                r = sqs.receive_message(QueueUrl=cfg.queue_url, MaxNumberOfMessages=10, WaitTimeSeconds=20)
                msgs = r.get("Messages", [])
                if msgs:
                    events: dict[str, str] = {}
                    for m in msgs:
                        events.update(parse_s3_events(m["Body"]))
                    if events:
                        log.info("SBOM 업로드 감지: %s", ", ".join(sorted(events)))
                        _run(graph, "sbom", events)
                        next_scan = time.time() + interval  # 방금 전체 검사했으니 주기 검사 미룸
                    for m in msgs:
                        sqs.delete_message(QueueUrl=cfg.queue_url, ReceiptHandle=m["ReceiptHandle"])
            except Exception:
                log.exception("SQS 처리 실패")
                _stop.wait(10)
        else:
            _stop.wait(20)
        if time.time() >= next_scan:
            _run(graph, "schedule")
            next_scan = time.time() + interval
        if time.time() >= next_watch:
            try:
                agent.watch_pipelines()
            except Exception:
                log.exception("MR CI 감시 실패")
            next_watch = time.time() + 60


def main() -> None:
    logging.basicConfig(level=os.environ.get("LOG_LEVEL", "INFO"), format="%(asctime)s %(levelname)s %(name)s %(message)s")
    import boto3

    cfg = load_config()
    log.info("설정: %s", json.dumps(cfg.redacted(), ensure_ascii=False))

    threading.Thread(target=_serve_http, args=(cfg.metrics_port,), daemon=True, name="http").start()

    s3 = boto3.client("s3", region_name=cfg.region)
    store = Store(s3=s3, bucket=cfg.sbom_bucket, key=cfg.state_key).load()
    metrics.refresh_open(store.findings)

    slack_client = None
    if cfg.slack_enabled:
        from slack_sdk import WebClient

        slack_client = WebClient(token=cfg.slack_bot_token)
    gitlab = None
    if cfg.gitlab_enabled:
        from .gitlab import GitLab

        gitlab = GitLab(cfg.gitlab_url, cfg.gitlab_token, cfg.app_repo)

    agent = SecopsAgent(Services(
        cfg=cfg,
        store=store,
        scanner=Scanner(cfg.sbom_bucket, cfg.inventory_path, s3=s3),
        llm=LLM(cfg.region, cfg.llm_main, cfg.llm_sub),
        gitlab=gitlab,
        notifier=Notifier(slack_client, cfg.slack_channel, cfg.grafana_url),
    ))
    graph = build_graph(agent)

    if cfg.slack_enabled and cfg.slack_app_token:
        from slack_bolt.adapter.socket_mode import SocketModeHandler

        app = build_bolt_app(cfg.slack_bot_token, agent.decide)
        handler = SocketModeHandler(app, cfg.slack_app_token)
        handler.connect()  # 백그라운드 연결 (버튼 클릭 수신)
        log.info("Slack Socket Mode 연결")
    else:
        log.warning("Slack 토큰 없음 → 알림은 로그로만, 버튼 없음")

    def _term(*_):
        _stop.set()

    signal.signal(signal.SIGTERM, _term)
    signal.signal(signal.SIGINT, _term)
    sqs = boto3.client("sqs", region_name=cfg.region) if cfg.queue_url else None
    worker(cfg, graph, agent, sqs)
    store.save()
    log.info("종료")


if __name__ == "__main__":
    main()
