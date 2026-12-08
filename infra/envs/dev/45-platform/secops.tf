# ===========================================================================
# 보안 에이전트 (SBOM 취약점 감시) — 2026-12-01
#   흐름: SBOM 업로드(SQS) 또는 주기 검사 → a3sbom 대조 → LLM(Bedrock) 요약·조치안
#         → 앱 저장소에 수정 MR → Slack 알림 [Accept]/[Reject] → Accept 시 머지 → CI·ArgoCD·Rollouts 로 반영
#         → 새 SBOM 업로드 → 재검사로 "해결 확인"
#   네트워크: 들어오는 요청 없음 (Slack Socket Mode·SQS 롱 폴링 = 에이전트가 먼저 나간다) → 인그레스 X, 메시 밖
#   권한: 40-eks secops Pod Identity (SBOM 읽기·state 쓰기·SQS·비밀 1개·Bedrock 지정 모델)
#   화면: Grafana "A3 보안 (SBOM 취약점)" 대시보드 (dashboards/a3-security.json)
#
#   역할 분담 (앱과 같은 GitOps)
#     Terraform(여기)  : 네임스페이스·서비스 계정·설정 ConfigMap·대시보드  ← 인프라가 정하는 값
#     manifest-repo    : apps/secops/sbom-agent.yaml (Deployment·Service)   ← 이미지 태그는 agent-tools CI 가 자동 수정
#     ArgoCD           : apps/secops 를 secops 네임스페이스에 동기화 (argocd.tf)
#   설정값을 바꾼 뒤에는 kubectl -n secops rollout restart deploy/sbom-agent (ConfigMap 은 파드 재시작 때 읽음)
# ===========================================================================

# 서비스 계정 — 40-eks secops Pod Identity 가 여기에 붙는다 (manifest 의 Deployment 가 이 이름을 쓴다)
resource "kubernetes_service_account_v1" "sbom_agent" {
  metadata {
    name      = "sbom-agent"
    namespace = kubernetes_namespace_v1.this["secops"].metadata[0].name
    labels    = { app = "sbom-agent" }
  }
}

# 에이전트 설정 — 다른 레이어 출력(버킷·큐·GitLab 주소)을 Terraform 이 채운다
resource "kubernetes_config_map_v1" "sbom_agent_config" {
  metadata {
    name      = "sbom-agent-config"
    namespace = kubernetes_namespace_v1.this["secops"].metadata[0].name
    labels    = { app = "sbom-agent" }
  }

  data = {
    AWS_REGION            = var.region
    SBOM_BUCKET           = local.db.sbom_bucket
    SBOM_EVENTS_QUEUE_URL = local.db.sbom_events_queue_url
    STATE_KEY             = "state/secops.json"
    SECRET_ID             = "${local.prefix}/secops/agent"
    GITLAB_URL            = local.tool.gitlab_internal_url
    GITLAB_WEB_URL        = local.tool.gitlab_url
    APP_REPO              = var.secops_app_repo
    APP_COMPONENTS        = jsonencode(var.secops_app_components)
    INVENTORY_PATH        = "/etc/a3/inventory/platform-assets.json"
    SCAN_INTERVAL_MINUTES = tostring(var.secops_scan_interval_minutes)
    DRY_RUN               = tostring(var.secops_dry_run)
    GRAFANA_DASHBOARD_URL = "http://localhost:13000/d/a3-security" # ui.sh 터널 기준
    METRICS_PORT          = "9108"
  }
}

# Grafana 대시보드 — 에이전트를 안 띄워도 만들어 둔다 (데이터 없으면 빈 화면)
resource "kubernetes_config_map_v1" "grafana_dashboard_security" {
  metadata {
    name      = "grafana-dashboard-a3-security"
    namespace = kubernetes_namespace_v1.this["monitoring"].metadata[0].name
    labels    = { grafana_dashboard = "1" }
  }

  data = {
    "a3-security.json" = file("${path.module}/dashboards/a3-security.json")
  }
}
