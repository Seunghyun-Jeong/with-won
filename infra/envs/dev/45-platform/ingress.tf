# ===========================================================================
# AWS Load Balancer Controller — Ingress → ALB 자동 생성
# ===========================================================================
resource "helm_release" "aws_lb_controller" {
  name       = "aws-load-balancer-controller"
  repository = local.chart_src.aws_lb_controller.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.aws_lb_controller.chart
  version    = var.chart_versions.aws_load_balancer_controller
  namespace  = "kube-system"

  values = [yamlencode({
    clusterName = local.eks.cluster_name
    region      = var.region
    vpcId       = local.net.vpc_id
    serviceAccount = {
      create = true
      name   = "aws-load-balancer-controller"
    }
  })]
}

# ===========================================================================
# ExternalDNS — 매일 새로 생기는 앱 ALB 2개에 서비스 도메인을 자동 연결
#   volpino.site → 채널 ALB, withwon.site → 업무 ALB (Ingress 의 hostname 어노테이션 기준)
#   권한은 40-eks external_dns_pod_identity (툴 도메인 + 서비스 도메인 2개 존만)
# ===========================================================================
resource "helm_release" "external_dns" {
  name       = "external-dns"
  repository = local.chart_src.external_dns.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.external_dns.chart
  version    = var.chart_versions.external_dns
  namespace  = "kube-system"

  values = [yamlencode({
    provider      = { name = "aws" }
    domainFilters = distinct(compact([var.domain, var.channel_domain, var.work_domain]))
    policy        = "sync"
    registry      = "txt"
    txtOwnerId    = local.eks.cluster_name
    env           = [{ name = "AWS_DEFAULT_REGION", value = var.region }]
    serviceAccount = {
      create = true
      name   = "external-dns"
    }
  })]

  depends_on = [helm_release.aws_lb_controller]
}
