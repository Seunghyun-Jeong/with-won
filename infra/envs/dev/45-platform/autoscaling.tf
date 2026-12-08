# ===========================================================================
# 오토스케일링 (2026-11-25 추가)
#   metrics-server     : 파드 CPU·메모리 실시간 값 → HPA 가 이걸 보고 파드 수 조절 (kubectl top 도 이걸 씀)
#   Cluster Autoscaler : 파드가 자리가 없어 Pending 이면 노드를 늘리고(최대 4, 40-eks node_max_size), 한가하면 줄인다(최소 2)
#   HPA 자체는 앱 배포 설정이라 manifest-repo 의 apps/*/hpa.yaml 에 둔다 (GitOps)
# ===========================================================================
resource "helm_release" "metrics_server" {
  name       = "metrics-server"
  repository = local.chart_src.metrics_server.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.metrics_server.chart
  version    = var.chart_versions.metrics_server
  namespace  = "kube-system"

  values = [yamlencode({
    replicas  = 1
    resources = { requests = { cpu = "50m", memory = "64Mi" }, limits = { memory = "128Mi" } }
  })]
}

resource "helm_release" "cluster_autoscaler" {
  name       = "cluster-autoscaler"
  repository = local.chart_src.cluster_autoscaler.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.cluster_autoscaler.chart
  version    = var.chart_versions.cluster_autoscaler
  namespace  = "kube-system"

  values = [yamlencode({
    cloudProvider    = "aws"
    awsRegion        = var.region
    fullnameOverride = "cluster-autoscaler"
    # EKS 관리형 노드 그룹 ASG 에는 k8s.io/cluster-autoscaler/<클러스터> 태그가 자동으로 붙는다
    autoDiscovery = { clusterName = local.eks.cluster_name }
    # 권한: 40-eks 의 cluster_autoscaler Pod Identity (이 SA 이름에 연결)
    rbac  = { serviceAccount = { create = true, name = "cluster-autoscaler" } }
    image = { tag = var.cluster_autoscaler_image_tag }
    extraArgs = {
      expander                      = "least-waste"
      "balance-similar-node-groups" = true
      "skip-nodes-with-system-pods" = false
      # dev 라 줄이는 것도 빨리 (기본 10분 → 5분)
      "scale-down-unneeded-time"   = "5m"
      "scale-down-delay-after-add" = "5m"
    }
    resources = { requests = { cpu = "50m", memory = "128Mi" }, limits = { memory = "256Mi" } }
  })]
}
