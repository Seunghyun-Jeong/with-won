output "cluster_name" {
  value = module.eks.cluster_name
}

output "cluster_endpoint" {
  value = module.eks.cluster_endpoint
}

output "cluster_certificate_authority_data" {
  value = module.eks.cluster_certificate_authority_data
}

output "kubeconfig_command" {
  value = "aws eks update-kubeconfig --region ${var.region} --name ${module.eks.cluster_name}"
}

output "gpu_node_enabled" {
  description = "45-platform 이 로컬 LLM 을 띄울지 판단"
  value       = var.enable_gpu_node
}

output "bedrock_models" {
  description = "45-platform 이 에이전트 설정(ConfigMap)으로 넘긴다"
  value       = var.bedrock_models
}

output "bedrock_endpoint_enabled" {
  value = var.enable_bedrock_endpoint
}
