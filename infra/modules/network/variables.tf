variable "name" {
  description = "리소스 이름 접두사 (예: a3-dev)"
  type        = string
}

variable "region" {
  type = string
}

variable "cidr" {
  type = string
}

variable "azs" {
  description = "사용할 가용 영역 목록 (서브넷 목록과 순서·개수가 같아야 함)"
  type        = list(string)
}

variable "public_subnets" {
  type = list(string)
}

variable "app_subnets" {
  description = "EKS 노드·파드, 툴 EC2 가 들어가는 private 서브넷"
  type        = list(string)
}

variable "data_subnets" {
  description = "RDS 가 들어가는 private 서브넷"
  type        = list(string)
}

variable "power" {
  description = "false 면 NAT·EIP 를 삭제한다 (매일 저녁 down)"
  type        = bool
  default     = true
}

variable "nat_per_az" {
  description = "true 면 AZ 마다 NAT 1개 (운영), false 면 1개만 (개발)"
  type        = bool
  default     = false
}

variable "private_zone_name" {
  description = "VPC 내부 전용 DNS 영역 (예: a3.internal)"
  type        = string
}
