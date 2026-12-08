# ===========================================================================
# 모니터링 — Prometheus·Grafana (클러스터가 매일 지워지므로 디스크 없이 운영)
# ===========================================================================
resource "helm_release" "monitoring" {
  name       = "kube-prometheus-stack"
  repository = local.chart_src.kube_prometheus_stack.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.kube_prometheus_stack.chart
  version    = var.chart_versions.kube_prometheus_stack
  namespace  = kubernetes_namespace_v1.this["monitoring"].metadata[0].name
  timeout    = 900

  values = [yamlencode({
    # EKS 는 컨트롤 플레인(etcd·scheduler·controller-manager)을 AWS 가 숨겨서 수집 불가,
    # kube-proxy 는 127.0.0.1 에만 열려 있다 → 끄지 않으면 "Down" 알림이 계속 울린다
    kubeEtcd              = { enabled = false }
    kubeScheduler         = { enabled = false }
    kubeControllerManager = { enabled = false }
    kubeProxy             = { enabled = false }
    defaultRules = {
      rules = {
        etcd                   = false
        kubeControllerManager  = false
        kubeProxy              = false
        kubeSchedulerAlerting  = false
        kubeSchedulerRecording = false
        windows                = false
      }
    }

    # A3 전용 알림 규칙 (alerts/a3-rules.yaml)
    additionalPrometheusRulesMap = {
      "a3-rules" = yamldecode(file("${path.module}/alerts/a3-rules.yaml"))
    }

    # 알림 → Discord/Slack. 웹훅을 넣기 전(enable_alert_webhook=false)에는 Alertmanager 만 뜨고 발송 안 함
    alertmanager = {
      enabled = true
      config  = local.alertmanager_config
      alertmanagerSpec = {
        replicas  = 1
        retention = "120h"
        resources = { requests = { cpu = "20m", memory = "64Mi" }, limits = { memory = "128Mi" } }
        # Secret alertmanager-webhook → /etc/alertmanager/secrets/alertmanager-webhook/url
        secrets = var.enable_alert_webhook ? ["alertmanager-webhook"] : []
      }
    }

    grafana = {
      persistence = { enabled = false }
      # 로그인하면 바로 A3 메인 대시보드 (아래 ConfigMap 을 사이드카가 이 경로에 넣는다)
      "grafana.ini" = {
        dashboards = { default_home_dashboard_path = "/tmp/dashboards/a3-overview.json" }
      }
      # RDS·앱 ALB·툴 EC2 지표. 권한은 40-eks 의 grafana Pod Identity (CloudWatch 읽기 전용)
      additionalDataSources = [{
        name     = "CloudWatch"
        type     = "cloudwatch"
        uid      = "cloudwatch"
        access   = "proxy"
        jsonData = { authType = "default", defaultRegion = var.region }
      }]
    }
    prometheus = {
      prometheusSpec = {
        retention = "1d"
        resources = { requests = { cpu = "200m", memory = "512Mi" } }
        # ServiceMonitor CRD 설치 순서 문제를 피하려고 고정 설정으로 수집
        additionalScrapeConfigs = concat([
          {
            # ArgoCD 앱 Sync/Health
            job_name       = "argocd"
            static_configs = [{ targets = ["argocd-application-controller-metrics.argocd.svc:8082"] }]
          },
          {
            # Fluent Bit (노드마다 1개) — 로그 전송량·실패 수
            job_name              = "fluent-bit"
            metrics_path          = "/api/v2/metrics/prometheus"
            kubernetes_sd_configs = [{ role = "endpoints", namespaces = { names = ["monitoring"] } }]
            relabel_configs = [
              { source_labels = ["__meta_kubernetes_service_name"], regex = "fluent-bit", action = "keep" },
              { source_labels = ["__meta_kubernetes_pod_node_name"], target_label = "node" },
            ]
          },
          {
            # 보안 에이전트 (secops.tf) — 취약점 현황·조치 상태·LLM 토큰. 에이전트가 없으면 대상 없음 (알림 X)
            job_name              = "secops"
            kubernetes_sd_configs = [{ role = "endpoints", namespaces = { names = ["secops"] } }]
            relabel_configs = [
              { source_labels = ["__meta_kubernetes_service_name"], regex = "sbom-agent-metrics", action = "keep" },
            ]
          },
          ], var.enable_istio ? [{
            # Istio (istiod·ztunnel·입구 게이트웨이·waypoint). Istio 가 파드에 prometheus.io/* 주석을 달아 둔다
            # istio_requests_total → Kiali 그래프, Rollouts 자동 분석(5xx 비율), A3MeshHttp5xx 알림
            # 앱 파드는 주석이 없어 수집 안 함 (mTLS STRICT 라 평문 수집은 어차피 거부됨)
            job_name              = "istio"
            kubernetes_sd_configs = [{ role = "pod", namespaces = { names = ["istio-system", "relief-app", "agent"] } }]
            relabel_configs = [
              { source_labels = ["__meta_kubernetes_pod_annotation_prometheus_io_scrape"], regex = "true", action = "keep" },
              { source_labels = ["__meta_kubernetes_pod_annotation_prometheus_io_path"], regex = "(.+)", target_label = "__metrics_path__", action = "replace" },
              {
                source_labels = ["__address__", "__meta_kubernetes_pod_annotation_prometheus_io_port"]
                regex         = "([^:]+)(?::\\d+)?;(\\d+)"
                replacement   = "$1:$2"
                target_label  = "__address__"
                action        = "replace"
              },
              { source_labels = ["__meta_kubernetes_namespace"], target_label = "namespace" },
              { source_labels = ["__meta_kubernetes_pod_name"], target_label = "pod" },
              { source_labels = ["__meta_kubernetes_pod_label_app"], target_label = "app" },
            ]
          }] : [],
          var.enable_argo_rollouts ? [{
            # Argo Rollouts — 롤아웃 단계·성공/실패 (A3RolloutDegraded 알림)
            job_name       = "argo-rollouts"
            static_configs = [{ targets = ["argo-rollouts-metrics.argo-rollouts.svc:8090"] }]
          }] : [],
        )
      }
    }
  })]

  set_sensitive = [{
    name  = "grafana.adminPassword"
    value = data.aws_secretsmanager_secret_version.grafana_admin.secret_string
  }]

  depends_on = [
    helm_release.aws_lb_controller,
    kubernetes_secret_v1.alert_webhook,
  ]
}

# Alertmanager 라우팅·수신처 (alerts/alertmanager.yaml.tftpl)
locals {
  alertmanager_config = yamldecode(templatefile("${path.module}/alerts/alertmanager.yaml.tftpl", {
    enable_webhook = var.enable_alert_webhook
    channel        = var.alert_channel
  }))
}

resource "kubernetes_secret_v1" "alert_webhook" {
  count = var.enable_alert_webhook ? 1 : 0

  metadata {
    name      = "alertmanager-webhook"
    namespace = kubernetes_namespace_v1.this["monitoring"].metadata[0].name
  }

  data = {
    url = data.aws_secretsmanager_secret_version.alert_webhook[0].secret_string
  }
}

# A3 메인 대시보드 — Grafana 사이드카가 grafana_dashboard=1 라벨을 보고 자동으로 불러온다
# (UI 에서 만든 대시보드는 클러스터가 지워질 때 사라지므로 코드로 관리)
resource "kubernetes_config_map_v1" "grafana_dashboard_a3" {
  metadata {
    name      = "grafana-dashboard-a3-overview"
    namespace = kubernetes_namespace_v1.this["monitoring"].metadata[0].name
    labels    = { grafana_dashboard = "1" }
  }

  # 매일 바뀔 수 있는 값(RDS·툴 서버 ID, 주소)은 Terraform 이 채워 넣는다
  data = {
    "a3-overview.json" = templatefile("${path.module}/dashboards/a3-overview.json.tftpl", {
      db_identifier     = local.db.db_identifier
      tools_instance_id = local.tool.tools_instance_id
      app_url           = "https://${local.app_fqdn}"
      gitlab_url        = local.tool.gitlab_url
    })
  }
}
