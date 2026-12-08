# ===========================================================================
# Argo Rollouts — 점진 배포 (2026-11-26 추가)
#   Argo CD 는 "무엇을" (Git → 클러스터), Rollouts 는 "어떻게" (새 버전이 옛 버전을 대체하는 방식)
#   manifest-repo 의 Rollout 이 기존 Deployment 를 참조(workloadRef)해서
#     backend           카나리 10→30→60→100%, 단계마다 Prometheus(Istio 지표)로 5xx 비율 검사 → 넘으면 자동 롤백
#     customer·employee 블루그린 (미리보기 → 2분 뒤 자동 전환, 그 전에 abort 가능)
#   트래픽 비율은 Gateway API 플러그인이 HTTPRoute 의 가중치를 바꿔서 정확히 나눈다
#   화면: ./scripts/ui.sh → http://localhost:13100 (진행 상황, promote/abort 버튼)
# ===========================================================================
resource "helm_release" "argo_rollouts" {
  count = var.enable_argo_rollouts ? 1 : 0

  name       = "argo-rollouts"
  repository = local.chart_src.argo_rollouts.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.argo_rollouts.chart
  version    = var.chart_versions.argo_rollouts
  namespace  = kubernetes_namespace_v1.this["argo-rollouts"].metadata[0].name

  values = [yamlencode({
    controller = {
      replicas  = 1
      resources = { requests = { cpu = "50m", memory = "128Mi" }, limits = { memory = "512Mi" } }
      # 지표 → Prometheus (롤아웃 실패 알림 A3RolloutDegraded)
      metrics = { enabled = true }
      # 컨트롤러가 시작할 때 GitHub 에서 받는다 (NAT 필요). 버전·sha256 고정 → 바뀐 바이너리는 거부
      trafficRouterPlugins = [{
        name     = "argoproj-labs/gatewayAPI"
        location = "https://github.com/argoproj-labs/rollouts-plugin-trafficrouter-gatewayapi/releases/download/${var.rollouts_gatewayapi_plugin.version}/gatewayapi-plugin-linux-amd64"
        sha256   = var.rollouts_gatewayapi_plugin.sha256
      }]
    }
    # HTTPRoute 가중치를 바꿀 권한 (차트 기본 true, 명시)
    providerRBAC = { enabled = true, providers = { gatewayAPI = true } }
    dashboard = {
      enabled   = true
      readonly  = false
      resources = { requests = { cpu = "20m", memory = "64Mi" }, limits = { memory = "256Mi" } }
    }
  })]

  # LB Controller 웹훅이 뜬 뒤에 (Service 생성 거부 방지)
  depends_on = [helm_release.gateway_api_crds, helm_release.aws_lb_controller]
}
