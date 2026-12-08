output "app_url" {
  description = "채널계 (피해자 고객 웹, 전체 공개)"
  value       = "https://${local.channel_fqdn}"
}

output "work_url" {
  description = "업무계 (직원 심사 웹, 허용 IP 만)"
  value       = local.work_fqdn != "" ? "https://${local.work_fqdn}" : "업무계 도메인 없음 (env.tfvars work_domain)"
}

output "manifest_repo_url" {
  value = local.manifest_repo_url
}

output "ingress_values" {
  description = "manifest-repo apps/relief-app/ingress.yaml 의 대문자 빈칸에 넣을 값 (./scripts/manifest-values.sh 가 자동으로 채움)"
  value = {
    CHANNEL_HOSTNAME        = local.channel_fqdn
    CHANNEL_CERTIFICATE_ARN = local.channel_cert_arn
    CHANNEL_ALB_SG_ID       = local.sec.alb_app_sg_id
    WORK_HOSTNAME           = local.work_fqdn
    WORK_CERTIFICATE_ARN    = local.work_cert_arn
    WORK_ALB_SG_ID          = local.sec.alb_work_sg_id
  }
}

output "argocd_access" {
  value = "kubectl -n argocd port-forward svc/argocd-server 8080:80  → http://localhost:8080 (admin / Secrets Manager a3-dev/argocd/admin 의 password)"
}

output "grafana_access" {
  value = "kubectl -n monitoring port-forward svc/kube-prometheus-stack-grafana 3000:80  → http://localhost:3000 (admin / Secrets Manager a3-dev/grafana/admin)"
}

output "logs_access" {
  value = "./scripts/ui.sh → http://localhost:15601 (OpenSearch Dashboards, admin / ./scripts/ui.sh pw)"
}

output "alertmanager_access" {
  value = "./scripts/ui.sh → http://localhost:19093 (알림 채널: enable_alert_webhook=true 후 Discord/Slack)"
}

output "rollouts_access" {
  value = var.enable_argo_rollouts ? "./scripts/ui.sh → http://localhost:13100 (Argo Rollouts 대시보드: 카나리 진행·promote·abort)" : "Argo Rollouts 꺼짐 (enable_argo_rollouts)"
}

output "kiali_access" {
  value = var.enable_istio && var.enable_kiali ? "./scripts/ui.sh → http://localhost:20001/kiali (Istio 화면: 서비스 그래프·mTLS·트래픽, 읽기 전용)" : "Kiali 꺼짐 (enable_istio·enable_kiali)"
}

output "llm_access" {
  value = local.llm_enabled ? join("\n", concat(
    [for k, m in var.llm_models : "http://llm-${k}.agent.svc:8000/v1 (model=${m.served_name})" if m.enabled],
    ["로컬 테스트: ./scripts/ui.sh → http://localhost:18000/v1 (main)"]
  )) : length(local.bedrock_models) > 0 ? join("\n", concat(
    ["Bedrock 서버리스 (ConfigMap secops/a3-llm-config)"],
    [for k, id in local.bedrock_models : "  ${k}: ${id}"],
    ["호출 확인: ./scripts/bedrock-check.sh"]
  )) : "LLM 꺼짐 (40-eks bedrock_models 또는 enable_gpu_node)"
}

output "secops_access" {
  value = var.enable_secops_agent ? join("\n", [
    "보안 에이전트: ArgoCD 앱 secops (manifest-repo apps/secops), dry_run=${var.secops_dry_run}",
    "로그: kubectl -n secops logs deploy/sbom-agent -f",
    "대시보드: ./scripts/ui.sh → http://localhost:13000/d/a3-security",
    "알림·승인: Slack (Secrets Manager ${local.prefix}/secops/agent 의 채널)",
  ]) : "보안 에이전트 꺼짐 (enable_secops_agent = false) — 대시보드는 있음: http://localhost:13000/d/a3-security"
}
