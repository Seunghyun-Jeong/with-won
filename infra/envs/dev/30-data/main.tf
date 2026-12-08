variable "db_instance_class" {
  type    = string
  default = "db.t4g.micro"
}

variable "db_engine_version" {
  description = "MySQL 메이저.마이너 (예: 8.4 — RDS 가 그 안의 기본 패치 버전을 고른다)"
  type        = string
  default     = "8.4"
}

variable "db_allocated_storage" {
  type    = number
  default = 20
}

variable "db_name" {
  type    = string
  default = "relief"
}

variable "db_username" {
  type    = string
  default = "relief_admin"
}

variable "db_dev_public" {
  description = "개발 기간에만 true: RDS 를 퍼블릭 서브넷에 두고 20-security 의 db_dev_cidrs 에서 직접 접속 허용"
  type        = bool
  default     = false
}

variable "rds_multi_az" {
  description = "운영 전환 시 true (자동 장애조치, 비용 2배)"
  type        = bool
  default     = false
}

data "terraform_remote_state" "network" {
  backend = "s3"
  config = {
    bucket = var.state_bucket
    key    = "${var.env}/10-network/terraform.tfstate"
    region = var.region
  }
}

data "terraform_remote_state" "security" {
  backend = "s3"
  config = {
    bucket = var.state_bucket
    key    = "${var.env}/20-security/terraform.tfstate"
    region = var.region
  }
}

locals {
  net = data.terraform_remote_state.network.outputs
  sec = data.terraform_remote_state.security.outputs
}

resource "aws_db_subnet_group" "this" {
  name       = "${local.prefix}-db"
  subnet_ids = local.net.data_subnet_ids
}

# 개발용 직접 접속을 켤 때만 쓰는 퍼블릭 서브넷 그룹
resource "aws_db_subnet_group" "public" {
  count      = var.db_dev_public ? 1 : 0
  name       = "${local.prefix}-db-public"
  subnet_ids = local.net.public_subnet_ids
}

# MySQL 설정: TLS 연결만 허용, 한글(utf8mb4), 서울 시간
resource "aws_db_parameter_group" "mysql" {
  name   = "${local.prefix}-mysql84"
  family = "mysql8.4"

  parameter {
    name  = "require_secure_transport"
    value = "1"
  }
  parameter {
    name  = "character_set_server"
    value = "utf8mb4"
  }
  parameter {
    name  = "collation_server"
    value = "utf8mb4_0900_ai_ci"
  }
  parameter {
    name  = "time_zone"
    value = "Asia/Seoul"
  }
  # 동시 접속 한도 (2026-12-07). micro(1GB) 기본값은 메모리 공식으로 60 → 실제 62까지 써서 거부가 났다
  #   EKS 파드(최대 4~6개 × 풀 10) + 팀원 로컬 백엔드 몇 개를 받을 수 있게 120 으로.
  #   대부분 Sleep(대기) 연결이라 메모리는 버틴다. 부족하면 db_instance_class 를 db.t4g.small 로 올릴 것
  #   동적 파라미터 → 재부팅 없이 바로 적용
  parameter {
    name         = "max_connections"
    value        = "120"
    apply_method = "immediate"
  }
}

resource "aws_db_instance" "this" {
  identifier     = "${local.prefix}-db"
  engine         = "mysql"
  engine_version = var.db_engine_version

  # 표준 지원이 끝나도 유료 연장 지원(Extended Support)으로 자동 전환되지 않게
  engine_lifecycle_support = "open-source-rds-extended-support-disabled"
  instance_class = var.db_instance_class

  allocated_storage = var.db_allocated_storage
  storage_type      = "gp3"

  # 저장 암호화는 생성할 때만 설정 가능 → 처음부터 켠다
  storage_encrypted = true
  kms_key_id        = local.sec.kms_key_arn

  db_name  = var.db_name
  username = var.db_username

  # 마스터 비번은 RDS 가 Secrets Manager 에 만들고 관리한다 (코드·state 에 평문 없음)
  manage_master_user_password   = true
  master_user_secret_kms_key_id = local.sec.kms_key_arn

  db_subnet_group_name   = var.db_dev_public ? aws_db_subnet_group.public[0].name : aws_db_subnet_group.this.name
  vpc_security_group_ids = [local.sec.rds_sg_id]
  publicly_accessible    = var.db_dev_public
  parameter_group_name   = aws_db_parameter_group.mysql.name
  multi_az               = var.rds_multi_az || var.ha # env.tfvars ha=true 면 2c 에 대기 DB (동기 복제)

  backup_retention_period    = 1
  auto_minor_version_upgrade = false
  apply_immediately          = true

  # dev 설정. 운영 전환 시 deletion_protection = true, skip_final_snapshot = false
  deletion_protection       = false
  skip_final_snapshot       = false
  final_snapshot_identifier = "${local.prefix}-db-final"
}
