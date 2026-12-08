output "kms_key_arn" {
  value = aws_kms_key.main.arn
}

output "alb_app_sg_id" {
  value = aws_security_group.alb_app.id
}

output "alb_gitlab_sg_id" {
  value = aws_security_group.alb_gitlab.id
}

output "tools_sg_id" {
  value = aws_security_group.tools.id
}

output "rds_sg_id" {
  value = aws_security_group.rds.id
}

output "certificate_arn" {
  value = aws_acm_certificate_validation.main.certificate_arn
}

output "public_zone_id" {
  value = data.aws_route53_zone.public.zone_id
}

output "public_zone_arn" {
  value = data.aws_route53_zone.public.arn
}

output "gitlab_root_secret_arn" {
  value = aws_secretsmanager_secret.gitlab_root.arn
}

output "argocd_admin_secret_arn" {
  value = aws_secretsmanager_secret.argocd_admin.arn
}

output "grafana_admin_secret_arn" {
  value = aws_secretsmanager_secret.grafana_admin.arn
}

output "argocd_repo_secret_arn" {
  value = aws_secretsmanager_secret.argocd_repo.arn
}


output "logs_sg_id" {
  value = aws_security_group.logs.id
}

output "opensearch_admin_secret_arn" {
  value = aws_secretsmanager_secret.opensearch_admin.arn
}

output "opensearch_fluentbit_secret_arn" {
  value = aws_secretsmanager_secret.opensearch_fluentbit.arn
}

output "alert_webhook_secret_arn" {
  value = aws_secretsmanager_secret.alert_webhook.arn
}

# ---------------------------------------------------------------------------
# 서비스 도메인 2개 (apps.tf, 2026-12-06)
# ---------------------------------------------------------------------------
output "app_domains" {
  description = "channel = 피해자 고객 웹, work = 직원 심사 웹"
  value       = local.app_domains
}

output "app_certificate_arns" {
  value = merge(
    { for k, d in local.app_domains : k => aws_acm_certificate_validation.main.certificate_arn if d == var.domain },
    { for k, v in aws_acm_certificate_validation.apps : k => v.certificate_arn },
  )
}

output "app_zone_arns" {
  value = { for k, z in data.aws_route53_zone.apps : k => z.arn }
}

output "alb_work_sg_id" {
  value = aws_security_group.alb_work.id
}

output "employee_allowed_cidrs" {
  value = local.employee_cidrs
}

output "backend_api_secret_arn" {
  value = aws_secretsmanager_secret.backend_api.arn
}

# WAF ACL ARN (waf.tf) — ./scripts/waf-attach.sh 가 읽어 manifest-repo ingress.yaml 에 넣는다
output "waf_acl_arns" {
  value = { for k, acl in aws_wafv2_web_acl.apps : k => acl.arn }
}

# GuardDuty (guardduty.tf)
output "guardduty_detector_id" {
  value = local.gd_detector_id
}
