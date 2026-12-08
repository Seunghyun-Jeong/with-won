# ===========================================================================
# 로그 수집 — Fluent Bit (노드마다 1개) → 로그 서버 EC2 의 OpenSearch (2026-11-25 추가)
#   수집 범위 : relief-app, agent, secops 네임스페이스
#   개인정보  : 노드를 떠나기 전에 Lua 필터가 주민번호·카드·휴대폰·계좌번호를 가린다
#   화면      : OpenSearch Dashboards (./scripts/ui.sh → http://localhost:15601)
#   설정 파일 : logging/service.conf, pipeline.conf, mask_pii.lua (폴더 이름을 차트 이름과 다르게: 같으면 helm 이 로컬 폴더를 차트로 읽음)
# ===========================================================================
resource "kubernetes_secret_v1" "fluent_bit_opensearch" {
  metadata {
    name      = "fluent-bit-opensearch"
    namespace = kubernetes_namespace_v1.this["monitoring"].metadata[0].name
  }

  data = {
    OPENSEARCH_USER     = "fluentbit"
    OPENSEARCH_PASSWORD = data.aws_secretsmanager_secret_version.opensearch_fluentbit.secret_string
  }
}

resource "helm_release" "fluent_bit" {
  name       = "fluent-bit"
  repository = local.chart_src.fluent_bit.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.fluent_bit.chart
  version    = var.chart_versions.fluent_bit
  namespace  = kubernetes_namespace_v1.this["monitoring"].metadata[0].name

  values = [yamlencode({
    kind = "DaemonSet"

    # 차트는 service + inputs + filters + outputs 를 이어 붙여 fluent-bit.conf 를 만든다.
    # 파이프라인 전체를 pipeline.conf 한 파일로 관리하므로 filters·outputs 는 비운다.
    config = {
      service       = file("${path.module}/logging/service.conf")
      inputs        = file("${path.module}/logging/pipeline.conf")
      filters       = ""
      outputs       = ""
      customParsers = ""
    }
    luaScripts = {
      "mask_pii.lua" = file("${path.module}/logging/mask_pii.lua")
    }

    env = [
      { name = "CLUSTER_NAME", value = local.eks.cluster_name },
      { name = "ENV_NAME", value = var.env },
      { name = "OPENSEARCH_HOST", value = local.tool.opensearch_host },
    ]
    envFrom = [{ secretRef = { name = kubernetes_secret_v1.fluent_bit_opensearch.metadata[0].name } }]

    # AL2023 노드는 containerd → /var/lib/docker 마운트 불필요
    daemonSetVolumes = [
      { name = "varlog", hostPath = { path = "/var/log" } },
      { name = "etcmachineid", hostPath = { path = "/etc/machine-id", type = "File" } },
    ]
    daemonSetVolumeMounts = [
      { name = "varlog", mountPath = "/var/log" },
      { name = "etcmachineid", mountPath = "/etc/machine-id", readOnly = true },
    ]

    resources = { requests = { cpu = "50m", memory = "64Mi" }, limits = { memory = "256Mi" } }
    # GPU 노드(taint)에도 떠서 LLM 파드 로그까지 수집
    tolerations = [{ operator = "Exists" }]
  })]
}
