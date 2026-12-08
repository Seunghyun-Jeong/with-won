variable "name" {
  type = string
}

variable "subnet_id" {
  description = "툴 EC2 를 둘 private 서브넷"
  type        = string
}

variable "security_group_ids" {
  type = list(string)
}

variable "instance_type" {
  type    = string
  default = "t3.xlarge"
}

variable "root_volume_size" {
  type    = number
  default = 30
}

variable "data_volume_size" {
  description = "GitLab·Runner·SonarQube 데이터용 EBS (GB). stop/start 해도 유지된다"
  type        = number
  default     = 100
}

variable "kms_key_arn" {
  type = string
}

variable "iam_instance_profile" {
  type = string
}

variable "user_data" {
  description = "첫 부팅 때만 실행된다. 이후 변경은 무시된다 (서버 재생성 방지)"
  type        = string
}

variable "power" {
  description = "true=running, false=stopped"
  type        = bool
  default     = true
}
