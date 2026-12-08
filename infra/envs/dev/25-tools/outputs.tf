output "tools_instance_id" {
  description = "SSM 접속용: aws ssm start-session --target <이 값>"
  value       = module.tools.instance_id
}

output "tools_private_ip" {
  description = "CI 에서 SonarQube 주소로 쓴다: http://<이 값>:9000"
  value       = module.tools.private_ip
}

output "gitlab_url" {
  value = "https://${local.gitlab_fqdn}"
}

output "gitlab_internal_url" {
  description = "ArgoCD 등 VPC 내부에서 쓰는 주소"
  value       = "http://${aws_route53_record.gitlab_internal.fqdn}"
}

output "logs_instance_id" {
  description = "로그 서버. ./scripts/ui.sh 가 이 값으로 OpenSearch Dashboards 포트 포워딩"
  value       = module.logs.instance_id
}

output "opensearch_host" {
  description = "Fluent Bit 이 로그를 보내는 주소 (VPC 내부 전용, 9200)"
  value       = aws_route53_record.logs_internal.fqdn
}

# SBOM 에이전트가 쓰는 자산 목록(45-platform 의 a3-asset-inventory)에 들어간다
output "tool_versions" {
  value = {
    gitlab     = var.gitlab_version
    runner     = var.runner_version
    sonarqube  = var.sonarqube_version
    postgres   = var.postgres_version
    opensearch = var.opensearch_version
  }
}

output "docker_cleanup_association_id" {
  value = aws_ssm_association.docker_cleanup.association_id
}
