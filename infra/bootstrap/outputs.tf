output "tfstate_bucket" {
  description = "envs/dev/backend.hcl 과 env.tfvars 의 state_bucket 에 넣을 값"
  value       = aws_s3_bucket.tfstate.bucket
}

output "state_principal_arns" {
  description = "state 객체를 읽고 쓸 수 있는 역할 (이 목록 밖은 Deny)"
  value       = local.state_principal_arns
}
