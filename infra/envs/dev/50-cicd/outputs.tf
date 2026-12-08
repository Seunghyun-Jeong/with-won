output "ecr_registry" {
  description = "GitLab CI 변수 ECR_REGISTRY 에 넣는다"
  value       = "${data.aws_caller_identity.current.account_id}.dkr.ecr.${var.region}.amazonaws.com"
}

output "ecr_repository_urls" {
  value = { for k, r in aws_ecr_repository.this : k => r.repository_url }
}
