# ---------------------------------------------------------------------------
# 공통 변수·provider (envs/dev/env.tfvars 에서 값이 들어온다)
# ★ 원본은 envs/dev/_shared/common.tf 하나. 수정은 거기서만 한다.
#   레이어별 common.tf 는 infra.sh 가 실행될 때마다 이 원본으로 자동 복사·덮어쓴다.
# ---------------------------------------------------------------------------
variable "team" {
  type = string
}

variable "env" {
  type = string
}

variable "region" {
  type = string
}

variable "state_bucket" {
  type = string
}

variable "domain" {
  type = string
}

variable "admin_cidrs" {
  type = list(string)
}

# 서비스 도메인 2개 (2026-12-06) — 둘 다 가비아에서 사서 Route 53 으로 NS 위임
#   channel_domain : 채널계 (피해자용 고객 웹)  → 전체 공개 ALB
#   work_domain    : 업무계 (은행 직원 심사 웹) → 허용 IP 만 통과하는 ALB
#   domain(위)     : GitLab 등 툴 전용으로 그대로 사용 (gitlab.<domain>)
variable "channel_domain" {
  type    = string
  default = ""
}

variable "work_domain" {
  type    = string
  default = ""
}

# 업무계 ALB 에 접속을 허용할 IP. 비우면 admin_cidrs 를 그대로 쓴다
#   시연 때 잠깐 전체 공개: ["0.0.0.0/0"] → ./scripts/infra.sh up (20-security 만 바뀜)
variable "employee_allowed_cidrs" {
  type    = list(string)
  default = []
}

# 고가용성(Multi-AZ) 운영 모드 — env.tfvars 의 ha 한 줄로 켜고 끈다
#   true : NAT 를 AZ 마다 1개(10-network) + RDS Multi-AZ 대기 DB(30-data)
#   false: 개발 모드 (NAT 1개, RDS Single-AZ) — 비용 절반
variable "ha" {
  type    = bool
  default = false
}

locals {
  prefix = "${var.team}-${var.env}"
}

provider "aws" {
  region = var.region

  default_tags {
    tags = {
      Team      = upper(var.team)
      Project   = "finance"
      Env       = var.env
      ManagedBy = "terraform"
    }
  }
}

data "aws_caller_identity" "current" {}
