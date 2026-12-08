# secops-agent — A3 보안 에이전트

SBOM 으로 우리 자산의 취약점을 찾아 Slack 으로 알리고, 고칠 수 있는 건 수정 MR 을 미리 만들어 둔다.
승인자가 Slack 에서 **Accept** 를 누르면 머지 → CI → ArgoCD → Argo Rollouts 카나리로 반영되고,
새 SBOM 이 올라오면 다시 검사해서 "해결 확인" 을 같은 스레드에 남긴다.

## 구조

```
secops/
  main.py      실행 (worker: SQS·주기 검사·MR CI 감시 / slack: Socket Mode / http: /metrics·/healthz)
  graph.py     LangGraph — collect → diff → triage → plan → open_mrs → guide → notify → close → finish
  agent.py     노드 구현 + Slack 결정(decide) + MR CI 감시(watch_pipelines)
  scanner.py   a3sbom 으로 S3 SBOM + 자산 목록 대조 (OSV · CISA KEV · EPSS)
  fixers.py    파일 수정 (pom.xml · build.gradle(.kts) · package.json · requirements.txt · Dockerfile)
  gitlab.py    MR 생성·상태·머지·닫기 (REST)
  slack.py     Block Kit 메시지 + 버튼 처리
  llm.py       Bedrock Converse (main: 요약·위험 / sub: 조치 절차). 실패하면 규칙 기반 문구
  store.py     상태 = S3 state/secops.json (중복 알림 방지 · MR · 승인 기록)
  metrics.py   Prometheus 지표 (Grafana "A3 보안" · 알림 규칙 a3-secops)
```

## 상태 흐름

```
new ─┬─ (자동 수정 가능) → mr_open ─(CI 통과)→ ready ─(Accept)→ accepted ─(새 SBOM 에서 사라짐)→ resolved
     │                            └(CI 실패)→ ci_failed           └(새 SBOM 에 남음)→ needs_manual
     │                    (Reject) → rejected   ※ 우선순위가 오르면 다시 알림
     ├─ (안내만) → guide_only ─(확인함)→ acknowledged ─→ resolved
     └─ (DRY_RUN) → dry_run
같은 자산에 새 건이 오면 결정 전 묶음은 superseded → 합쳐서 새 MR·메시지
```

## 안전장치

- Accept 버튼은 **MR CI 통과 후에만** 나타나고, 누를 때 한 번 더 확인 창
- 승인자(`slack_approvers`)가 아니면 머지 안 됨 (거부 횟수는 대시보드에 표시)
- 머지는 확인한 커밋(sha)일 때만 — 그 사이 누가 푸시하면 실패
- LLM 에는 CVE 공개 정보 + 패키지 이름·버전 + 자산 역할만 (SBOM 원본·내부 주소·토큰 X)
- `DRY_RUN=true` 면 알림만 (MR·머지 없음)

## 로컬 테스트

```bash
cd agent-tools
python3 -m venv .venv && . .venv/bin/activate
pip install -r secops-agent/requirements-dev.txt
python -m pytest -q a3sbom/tests secops-agent/tests
```

## 환경변수 (45-platform/secops.tf 가 채움)

| 이름 | 뜻 |
|---|---|
| SBOM_BUCKET / SBOM_EVENTS_QUEUE_URL / STATE_KEY | SBOM 버킷, 업로드 이벤트 큐, 상태 파일 |
| SECRET_ID | Secrets Manager (Slack·GitLab 토큰, 채널, 승인자) |
| GITLAB_URL / APP_REPO / APP_COMPONENTS | MR 을 올릴 저장소와 자산→폴더 |
| LLM_MAIN_MODEL / LLM_SUB_MODEL | Bedrock 추론 프로필 (ConfigMap a3-llm-config) |
| SCAN_INTERVAL_MINUTES / DRY_RUN | 주기 검사 간격, 알림만 모드 |
