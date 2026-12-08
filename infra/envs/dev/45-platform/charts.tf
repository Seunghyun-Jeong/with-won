# ---------------------------------------------------------------------------
# Helm 차트 로컬 캐시 (2026-12-01)
#
# 문제: argo-helm · autoscaler · fluent-bit · prometheus-community · external-dns 등
#       대부분의 차트 .tgz 가 GitHub Releases 에 있어서, GitHub 다운로드가 잠깐 막히면
#       apply 뿐 아니라 destroy(down)까지 "Error locating chart ... : 618" 로 멈춘다.
# 해결: scripts/fetch-charts.sh 가 차트를 재시도하며 미리 받아 두고(~/.cache/a3-helm-charts),
#       여기서 파일이 있으면 그 파일을, 없으면 원래 저장소를 쓴다.
#       → 캐시가 한 번 차면 GitHub 상태와 상관없이 up / down 이 된다.
#       캐시 경로는 infra.sh 가 TF_VAR_chart_cache_dir 로 넘긴다 (zip 을 새로 풀어도 유지).
# ---------------------------------------------------------------------------
variable "chart_cache_dir" {
  description = "미리 받아 둔 Helm 차트(.tgz) 폴더. 비우면 원래 저장소에서 받는다"
  type        = string
  default     = ""
}

locals {
  # fetch-charts.sh 가 이 목록을 읽어서 받는다 (terraform console)
  helm_charts = {
    aws_lb_controller     = { repo = "https://aws.github.io/eks-charts", chart = "aws-load-balancer-controller", version = var.chart_versions.aws_load_balancer_controller }
    external_dns          = { repo = "https://kubernetes-sigs.github.io/external-dns/", chart = "external-dns", version = var.chart_versions.external_dns }
    argo_cd               = { repo = "https://argoproj.github.io/argo-helm", chart = "argo-cd", version = var.chart_versions.argo_cd }
    argocd_apps           = { repo = "https://argoproj.github.io/argo-helm", chart = "argocd-apps", version = var.chart_versions.argocd_apps }
    argo_rollouts         = { repo = "https://argoproj.github.io/argo-helm", chart = "argo-rollouts", version = var.chart_versions.argo_rollouts }
    kube_prometheus_stack = { repo = "https://prometheus-community.github.io/helm-charts", chart = "kube-prometheus-stack", version = var.chart_versions.kube_prometheus_stack }
    metrics_server        = { repo = "https://kubernetes-sigs.github.io/metrics-server/", chart = "metrics-server", version = var.chart_versions.metrics_server }
    cluster_autoscaler    = { repo = "https://kubernetes.github.io/autoscaler", chart = "cluster-autoscaler", version = var.chart_versions.cluster_autoscaler }
    fluent_bit            = { repo = "https://fluent.github.io/helm-charts", chart = "fluent-bit", version = var.chart_versions.fluent_bit }
    istio_base            = { repo = local.istio_repo, chart = "base", version = var.chart_versions.istio }
    istiod                = { repo = local.istio_repo, chart = "istiod", version = var.chart_versions.istio }
    istio_cni             = { repo = local.istio_repo, chart = "cni", version = var.chart_versions.istio }
    ztunnel               = { repo = local.istio_repo, chart = "ztunnel", version = var.chart_versions.istio }
    kiali_server          = { repo = "https://kiali.org/helm-charts", chart = "kiali-server", version = var.chart_versions.kiali_server }
    nvidia_device_plugin  = { repo = "https://nvidia.github.io/k8s-device-plugin", chart = "nvidia-device-plugin", version = var.chart_versions.nvidia_device_plugin }
  }

  chart_src = {
    for k, v in local.helm_charts : k => (
      var.chart_cache_dir != "" && v.version != null && fileexists("${var.chart_cache_dir}/${v.chart}-${coalesce(v.version, "x")}.tgz")
      ? { repository = null, chart = "${var.chart_cache_dir}/${v.chart}-${coalesce(v.version, "x")}.tgz" }
      : { repository = v.repo, chart = v.chart }
    )
  }
}

# ---------------------------------------------------------------------------
# 로컬 차트(charts/a3-*) 내용 지문
#   helm provider 는 로컬 차트의 templates 가 바뀌어도 버전이 같으면 "변경 없음"으로 본다
#   (2026-12-02 실제: gateway.yaml 에 gw-ha 를 넣었는데 up 에 반영 안 됨)
#   → 파일 내용 해시를 values 에 넣어서, 템플릿이 바뀌면 helm upgrade 가 일어나게
# ---------------------------------------------------------------------------
locals {
  local_chart_hash = {
    for c in ["a3-mesh", "a3-llm", "gateway-api-crds"] : c => sha1(join("", [
      for f in sort(fileset("${path.module}/charts/${c}", "**")) : filesha1("${path.module}/charts/${c}/${f}")
    ]))
  }
}
