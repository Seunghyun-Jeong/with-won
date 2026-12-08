# ===========================================================================
# 로컬 LLM — vLLM 으로 오픈 모델을 클러스터 안에서만 서빙 (2026-11-30 추가)
#   왜 로컬인가: SBOM(우리 자산 목록)·내부 정보를 외부 LLM API 로 보내지 않기 위해
#   GPU 노드 : 40-eks enable_gpu_node (g6e.xlarge, L40S 48GB) — 라벨 a3/role=llm, taint nvidia.com/gpu
#   모델     : terraform.tfvars 의 llm_models (main = Qwen3.8-27B FP8, sub = Qwen3.6-35B-A3B)
#   가중치   : 처음 한 번 Hugging Face → S3(30-data llm-models 버킷), 이후 매일 S3 → 노드 (charts/a3-llm/files/fetch_model.py)
#   주소     : http://llm-<key>.agent.svc:8000/v1 (OpenAI 호환) — 메시 접근 정책상 llm_clients 만 호출 가능
# ===========================================================================
locals {
  llm_enabled = var.enable_llm && try(local.eks.gpu_node_enabled, false)
}

# GPU 를 쿠버네티스 자원(nvidia.com/gpu)으로 등록 — EKS NVIDIA 이미지에는 드라이버만 있고 이건 없다
resource "helm_release" "nvidia_device_plugin" {
  count = local.llm_enabled ? 1 : 0

  name       = "nvidia-device-plugin"
  repository = local.chart_src.nvidia_device_plugin.repository # charts.tf (캐시 있으면 로컬 .tgz)
  chart      = local.chart_src.nvidia_device_plugin.chart
  version    = var.chart_versions.nvidia_device_plugin
  namespace  = "kube-system"

  values = [yamlencode({
    # 차트 기본값은 GPU Feature Discovery 라벨이 있는 노드만 고른다 → 우리 GPU 노드 라벨로 지정
    affinity     = {}
    nodeSelector = { "a3/role" = "llm" }
    tolerations  = [{ key = "nvidia.com/gpu", operator = "Exists", effect = "NoSchedule" }]
  })]
}

resource "helm_release" "a3_llm" {
  count = local.llm_enabled ? 1 : 0

  name      = "a3-llm"
  chart     = "${path.module}/charts/a3-llm"
  namespace = kubernetes_namespace_v1.this["agent"].metadata[0].name

  # 첫 실행은 모델(수십 GB)을 Hugging Face 에서 받느라 20~40분 → up 을 붙잡지 않게 기다리지 않는다
  # 진행 확인: kubectl -n agent logs deploy/llm-main -c fetch-model -f
  wait = false

  values = [yamlencode({
    chartHash      = local.local_chart_hash["a3-llm"] # charts.tf
    serviceAccount = "llm"
    image          = "vllm/vllm-openai:${var.vllm_image_tag}"
    region         = var.region
    modelBucket    = local.db.llm_models_bucket
    models = {
      for k, m in var.llm_models : k => {
        enabled              = m.enabled
        hfId                 = m.hf_id
        servedName           = m.served_name
        maxModelLen          = m.max_model_len
        gpuMemoryUtilization = m.gpu_memory_utilization
        extraArgs            = m.extra_args
      }
    }
  })]

  depends_on = [helm_release.nvidia_device_plugin, helm_release.a3_mesh]
}

# ===========================================================================
# 자산 목록 (보안 에이전트용) — 앱 이미지 SBOM(CI → S3) 으로 안 잡히는 플랫폼·툴 버전
#   보안 에이전트(secops/sbom-agent)가 이 목록 + S3 의 앱 SBOM 을 합쳐 취약점과 대조한다
#   버전은 Terraform 변수·다른 레이어 출력에서 자동으로 채운다 (버전 올리면 같이 바뀜)
# ===========================================================================
resource "kubernetes_config_map_v1" "asset_inventory" {
  metadata {
    name      = "a3-asset-inventory"
    namespace = kubernetes_namespace_v1.this["secops"].metadata[0].name
  }

  data = {
    "platform-assets.json" = templatefile("${path.module}/inventory/platform-assets.json.tftpl", {
      env              = var.env
      istio            = var.chart_versions.istio
      kiali            = var.chart_versions.kiali_server
      vllm             = trimprefix(var.vllm_image_tag, "v")
      llm_enabled      = local.llm_enabled # 꺼 둔 vLLM 은 자산 목록에서 뺀다 (안 쓰는 걸 검사하면 오탐)
      cluster_auto     = trimprefix(var.cluster_autoscaler_image_tag, "v")
      tools            = local.tool.tool_versions
      mysql            = local.db.db_engine_version
      sbom_bucket      = local.db.sbom_bucket
      app_url          = "https://${local.channel_fqdn}"
      work_url         = local.work_fqdn != "" ? "https://${local.work_fqdn}" : ""
      gitlab_url       = local.tool.gitlab_url
    })
  }
}

# ===========================================================================
# 에이전트 LLM 설정 — Bedrock 서버리스 (2026-11-30)
#   모델 ID 는 40-eks bedrock_models 한 곳에서 관리 → 여기선 ConfigMap 으로만 넘긴다
#   보안 에이전트(charts/a3-secops)가 envFrom 으로 읽는다
#   권한은 Pod Identity(secops/sbom-agent) 가 처리 → 키·토큰 없음
# ===========================================================================
locals {
  bedrock_models = try(local.eks.bedrock_models, {})
}

resource "kubernetes_config_map_v1" "llm_config" {
  count = length(local.bedrock_models) > 0 ? 1 : 0

  metadata {
    name      = "a3-llm-config"
    namespace = kubernetes_namespace_v1.this["secops"].metadata[0].name
  }

  data = merge(
    {
      LLM_PROVIDER   = "bedrock"
      AWS_REGION     = var.region
      BEDROCK_REGION = var.region
    },
    { for k, id in local.bedrock_models : "LLM_${upper(k)}_MODEL" => id }
  )
}
