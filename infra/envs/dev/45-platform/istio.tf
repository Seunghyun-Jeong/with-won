# ===========================================================================
# 서비스 메시 — Istio ambient 모드 (2026-11-26 추가)
#   사이드카 없음: 앱 파드는 그대로, 네임스페이스 라벨(namespaces.tf)만으로 메시에 들어간다
#     ztunnel   노드마다 1개. mTLS 암호화 + L4 접근 제어
#     waypoint  agent 네임스페이스 (Envoy, L7 정책). 로컬 LLM 을 켤 때만 뜬다 (enable_llm)
#     게이트웨이  relief-app 입구 (Envoy). ALB 뒤에서 /api·/ 경로 분기와 카나리 비율 분배
#   설치 순서: Gateway API CRD → istio-base(CRD) → istiod → istio-cni → ztunnel → a3-mesh(게이트웨이·정책) → Kiali
#   차트 저장소: 1.31 부터 Google 저장소 배포 중단 → blob.istio.io
# ===========================================================================
locals {
  istio_repo = "https://blob.istio.io/istio-release/charts"
  istio_ns   = "istio-system"
}

# Gateway API CRD (HTTPRoute·Gateway). 공식 Helm 차트가 없어 원본 YAML 을 로컬 차트로 감쌌다
resource "helm_release" "gateway_api_crds" {
  count = var.enable_istio ? 1 : 0

  name      = "gateway-api-crds"
  chart     = "${path.module}/charts/gateway-api-crds"
  namespace = "kube-system"

  values = [yamlencode({ chartHash = local.local_chart_hash["gateway-api-crds"] })] # charts.tf

  # LB Controller 웹훅(Service 생성 검사)이 뜬 뒤에 시작 → 뒤따르는 istiod 등이 Service 를 만들 때
  # "no endpoints available for service aws-load-balancer-webhook-service" 방지 (2026-12-01 실제 발생)
  depends_on = [helm_release.aws_lb_controller]
}

resource "helm_release" "istio_base" {
  count = var.enable_istio ? 1 : 0

  name       = "istio-base"
  repository = local.chart_src.istio_base.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.istio_base.chart
  version    = var.chart_versions.istio
  namespace  = kubernetes_namespace_v1.this[local.istio_ns].metadata[0].name

  values = [yamlencode({
    defaultRevision = "default"
  })]

  depends_on = [helm_release.gateway_api_crds]
}

# 컨트롤 플레인. 기본 요청량(메모리 2Gi)이 노드 2대짜리 dev 에는 커서 줄인다
resource "helm_release" "istiod" {
  count = var.enable_istio ? 1 : 0

  name       = "istiod"
  repository = local.chart_src.istiod.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.istiod.chart
  version    = var.chart_versions.istio
  namespace  = kubernetes_namespace_v1.this[local.istio_ns].metadata[0].name
  timeout    = 600

  values = [yamlencode({
    profile = "ambient"
    pilot = {
      autoscaleEnabled = false
      replicaCount     = 1
      resources        = { requests = { cpu = "100m", memory = "256Mi" }, limits = { memory = "1Gi" } }
    }
    meshConfig = {
      # 게이트웨이·waypoint 접근 로그 → 표준출력 → Fluent Bit 가 OpenSearch 로 (relief-app·agent 네임스페이스만 수집)
      accessLogFile = "/dev/stdout"
    }
  })]

  depends_on = [helm_release.istio_base]
}

# 노드 네트워크 설정 (DaemonSet). 앱 파드 트래픽을 ztunnel 로 돌리는 역할 → 앱 파드에 NET_ADMIN 불필요
resource "helm_release" "istio_cni" {
  count = var.enable_istio ? 1 : 0

  name       = "istio-cni"
  repository = local.chart_src.istio_cni.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.istio_cni.chart
  version    = var.chart_versions.istio
  namespace  = kubernetes_namespace_v1.this[local.istio_ns].metadata[0].name

  values = [yamlencode({
    profile = "ambient"
    # GPU 노드(taint)에도 떠야 그 노드의 LLM 파드가 메시에 들어간다
    tolerations = [{ operator = "Exists" }]
  })]

  depends_on = [helm_release.istiod]
}

# 노드 프록시 (DaemonSet). 기본 요청량(200m/512Mi)을 dev 규모로 줄인다
resource "helm_release" "ztunnel" {
  count = var.enable_istio ? 1 : 0

  name       = "ztunnel"
  repository = local.chart_src.ztunnel.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.ztunnel.chart
  version    = var.chart_versions.istio
  namespace  = kubernetes_namespace_v1.this[local.istio_ns].metadata[0].name

  values = [yamlencode({
    resources   = { requests = { cpu = "50m", memory = "128Mi" }, limits = { memory = "512Mi" } }
    tolerations = [{ operator = "Exists" }] # GPU 노드 포함 모든 노드
  })]

  depends_on = [helm_release.istio_cni]
}

# A3 메시 기본 설정 (로컬 차트 charts/a3-mesh)
#   입구 게이트웨이, (LLM 켤 때) waypoint, mTLS STRICT, 최소 권한 접근 정책 (고객 웹·직원 웹·백엔드는 게이트웨이 경유만)
#   앱 배포 설정(Rollout·HTTPRoute)은 manifest-repo, 메시 보안·게이트웨이는 인프라(여기)가 관리
resource "helm_release" "a3_mesh" {
  count = var.enable_istio ? 1 : 0

  name      = "a3-mesh"
  chart     = "${path.module}/charts/a3-mesh"
  namespace = kubernetes_namespace_v1.this[local.istio_ns].metadata[0].name

  values = [yamlencode({
    chartHash      = local.local_chart_hash["a3-mesh"] # charts.tf — 템플릿 바뀌면 upgrade
    appNamespace   = kubernetes_namespace_v1.this["relief-app"].metadata[0].name
    agentNamespace = kubernetes_namespace_v1.this["agent"].metadata[0].name
    authz          = { enabled = true }
    channelHost    = var.channel_domain # 채널계 도메인 → 직원 API 403 (authz.yaml)
    llm = {
      enabled  = local.llm_enabled
      services = [for k, m in var.llm_models : "llm-${k}" if m.enabled]
      clients  = var.llm_clients
    }
  })]

  depends_on = [helm_release.ztunnel]
}

# ===========================================================================
# Kiali — Istio 화면 (서비스 그래프, mTLS 자물쇠, 요청 수·에러율, 카나리 비율)
#   ./scripts/ui.sh → http://localhost:20001/kiali
#   port-forward 로만 접속 → 로그인 없음(anonymous) + 읽기 전용 (설정 변경은 코드로만)
# ===========================================================================
resource "helm_release" "kiali" {
  count = var.enable_istio && var.enable_kiali ? 1 : 0

  name       = "kiali-server"
  repository = local.chart_src.kiali_server.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.kiali_server.chart
  version    = var.chart_versions.kiali_server
  namespace  = kubernetes_namespace_v1.this[local.istio_ns].metadata[0].name

  values = [yamlencode({
    istio_namespace = local.istio_ns
    auth            = { strategy = "anonymous" }
    deployment = {
      view_only_mode = true
      replicas       = 1
      resources      = { requests = { cpu = "50m", memory = "128Mi" }, limits = { memory = "512Mi" } }
    }
    external_services = {
      prometheus = { url = "http://kube-prometheus-stack-prometheus.monitoring.svc:9090" }
      grafana    = { enabled = false }
      tracing    = { enabled = false }
    }
  })]

  depends_on = [helm_release.a3_mesh, helm_release.monitoring]
}
