# ===========================================================================
# Argo CD — 비번·저장소 연결 전부 선언형 (매일 재설치돼도 같은 상태)
# ===========================================================================
resource "helm_release" "argocd" {
  name       = "argocd"
  repository = local.chart_src.argo_cd.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.argo_cd.chart
  version    = var.chart_versions.argo_cd
  namespace  = kubernetes_namespace_v1.this["argocd"].metadata[0].name

  values = [yamlencode({
    dex           = { enabled = false }
    notifications = { enabled = false }
    # 앱 Sync/Health 상태를 Prometheus 가 수집 → Grafana 메인 대시보드에 표시
    controller = { metrics = { enabled = true } }
    configs = {
      params = {
        # 접속은 kubectl port-forward 로만 (Ingress 미노출)
        "server.insecure" = true
      }
      repositories = local.argocd_repositories_public
    }
  })]

  # 비밀번호는 plan/destroy 출력에 찍히지 않게 values 가 아니라 set_sensitive 로
  #   저장소 접속 토큰도 같은 이유로 set_sensitive (2026-12-06: values 에 있으면 plan 에 평문으로 찍힘)
  set_sensitive = concat(
    [{
      name  = "configs.secret.argocdServerAdminPassword"
      value = local.argocd_admin.bcrypt
    }],
    [for name, repo in local.argocd_repositories : {
      name  = "configs.repositories.${name}.password"
      value = repo.password
    }],
  )

  # LB Controller 의 웹훅이 준비되기 전에 Service 를 만들면 실패하므로 순서를 건다
  depends_on = [helm_release.aws_lb_controller]
}

# Application 등록 (manifest-repo 의 apps/<이름> 경로를 각 네임스페이스에 동기화)
resource "helm_release" "argocd_apps" {
  count = var.enable_argocd_apps ? 1 : 0

  name       = "argocd-apps"
  repository = local.chart_src.argocd_apps.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.argocd_apps.chart
  version    = var.chart_versions.argocd_apps
  namespace  = kubernetes_namespace_v1.this["argocd"].metadata[0].name

  values = [yamlencode({
    applications = {
      # secops = 보안 에이전트 (enable_secops_agent). 이미지 태그는 agent-tools CI 가 manifest-repo 에서 수정
      # 2026-12-06 업무용 AI 에이전트 앱(agent) 삭제 → AI 는 백엔드 안에서 동작
      for app in concat(["relief-app"], var.enable_secops_agent ? ["secops"] : []) : app => {
        namespace  = "argocd"
        project    = "default"
        finalizers = ["resources-finalizer.argocd.argoproj.io"]
        # 서버 사이드 비교: 쿠버네티스가 채우는 기본값(HTTPRoute 의 group·kind·matches 등)까지 반영해서 비교
        #   (클라이언트 비교는 기본값을 한쪽에서만 빼버려 Git 과 똑같아도 OutOfSync 로 남는 경우가 있음)
        annotations = { "argocd.argoproj.io/compare-options" = "ServerSideDiff=true" }
        source = {
          repoURL        = local.manifest_repo_url
          targetRevision = "main"
          path           = "apps/${app}"
        }
        destination = {
          server    = "https://kubernetes.default.svc"
          namespace = app
        }
        syncPolicy = {
          automated = { prune = true, selfHeal = true }
          # RespectIgnoreDifferences: 아래 무시 항목은 selfHeal 동기화 때도 덮어쓰지 않는다
          syncOptions = ["CreateNamespace=false", "RespectIgnoreDifferences=true"]
        }
        # Argo Rollouts 가 배포 중에 바꾸는 값 → Git 과 달라도 정상 (안 무시하면 OutOfSync + selfHeal 이 카나리를 되돌림)
        ignoreDifferences = [
          {
            # 카나리 비율 (Gateway API 플러그인이 HTTPRoute 가중치를 10→30→60→100 으로 조정)
            group             = "gateway.networking.k8s.io"
            kind              = "HTTPRoute"
            jqPathExpressions = [".spec.rules[].backendRefs[]?.weight"]
            jsonPointers      = ["/metadata/labels/rollouts.argoproj.io~1gatewayapi-canary"]
          },
          {
            # stable·canary·preview 서비스가 어느 버전 파드를 가리킬지 (rollouts-pod-template-hash)
            group        = ""
            kind         = "Service"
            jsonPointers = ["/spec/selector/rollouts-pod-template-hash"]
          },
          {
            # Rollout 이 넘겨받은 기존 Deployment 를 0 으로 줄임
            group        = "apps"
            kind         = "Deployment"
            jsonPointers = ["/spec/replicas"]
          },
        ]
      }
    }
  })]

  depends_on = [
    helm_release.argocd,
    helm_release.aws_lb_controller,
    helm_release.external_dns,
    kubernetes_secret_v1.relief_backend_db,
    kubernetes_secret_v1.relief_backend_api,
    kubernetes_secret_v1.relief_employee_api,
    kubernetes_config_map_v1.relief_backend_env,
    kubernetes_config_map_v1.ingress_settings,
    # manifest-repo 의 Rollout·HTTPRoute 는 아래 CRD 가 먼저 있어야 동기화된다
    helm_release.argo_rollouts,
    helm_release.a3_mesh,
    # secops 앱: 서비스 계정·설정이 먼저 있어야 파드가 뜬다
    kubernetes_service_account_v1.sbom_agent,
    kubernetes_config_map_v1.sbom_agent_config,
    kubernetes_config_map_v1.asset_inventory,
  ]
}