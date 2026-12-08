# ===========================================================================
# 네임스페이스
# ===========================================================================
# monitoring 은 node-exporter 가 노드 정보를 읽느라 hostNetwork·hostPID·hostPath 를 써서
# baseline 에서는 파드가 거부된다 → monitoring 만 privileged
# istio-system 은 istio-cni·ztunnel 이 노드 네트워크를 다뤄서 privileged (앱 네임스페이스는 baseline 유지)
locals {
  namespace_psa = merge(
    {
      "relief-app" = "baseline"
      "agent"      = "baseline"
      "secops"     = "restricted" # 보안 에이전트 (메시 밖: 들어오는 요청 없음, Slack·GitLab·AWS 로 나가기만)
      "argocd"     = "baseline"
      "monitoring" = "privileged"
    },
    var.enable_istio ? { "istio-system" = "privileged" } : {},
    var.enable_argo_rollouts ? { "argo-rollouts" = "baseline" } : {},
  )

  # Istio ambient 에 들어갈 네임스페이스 (파드 수정·재시작 없이 라벨만으로 메시 편입)
  #   agent 는 로컬 LLM 전용 (업무용 에이전트는 2026-12-06 삭제). LLM 을 켤 때만 waypoint(L7 프록시)를 거치게
  mesh_labels = var.enable_istio ? {
    "relief-app" = { "istio.io/dataplane-mode" = "ambient" }
    "agent" = merge(
      { "istio.io/dataplane-mode" = "ambient" },
      local.llm_enabled ? { "istio.io/use-waypoint" = "waypoint" } : {},
    )
  } : {}
}

resource "kubernetes_namespace_v1" "this" {
  for_each = local.namespace_psa

  metadata {
    name = each.key
    labels = merge(
      {
        "pod-security.kubernetes.io/enforce" = each.value
        "pod-security.kubernetes.io/warn"    = "restricted"
      },
      # lookup(..., {}) 은 LLM 꺼짐(라벨 모양이 같아짐)일 때 타입 오류 → try 로 (2026-12-07)
      try(local.mesh_labels[each.key], {}),
    )
  }
}

# 기본 StorageClass (EBS gp3, KMS 암호화)
resource "kubernetes_storage_class_v1" "gp3" {
  metadata {
    name = "gp3"
    annotations = {
      "storageclass.kubernetes.io/is-default-class" = "true"
    }
  }

  storage_provisioner    = "ebs.csi.aws.com"
  reclaim_policy         = "Delete"
  volume_binding_mode    = "WaitForFirstConsumer"
  allow_volume_expansion = true

  parameters = {
    type      = "gp3"
    encrypted = "true"
    kmsKeyId  = local.sec.kms_key_arn
  }
}
