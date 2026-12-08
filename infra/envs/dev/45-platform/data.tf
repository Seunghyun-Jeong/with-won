# 다른 레이어 output(remote state) + Secrets Manager 비밀값 읽기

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

data "terraform_remote_state" "tools" {
  backend = "s3"
  config = {
    bucket = var.state_bucket
    key    = "${var.env}/25-tools/terraform.tfstate"
    region = var.region
  }
}

data "terraform_remote_state" "data" {
  backend = "s3"
  config = {
    bucket = var.state_bucket
    key    = "${var.env}/30-data/terraform.tfstate"
    region = var.region
  }
}

data "terraform_remote_state" "eks" {
  backend = "s3"
  config = {
    bucket = var.state_bucket
    key    = "${var.env}/40-eks/terraform.tfstate"
    region = var.region
  }
}

locals {
  net  = data.terraform_remote_state.network.outputs
  sec  = data.terraform_remote_state.security.outputs
  tool = data.terraform_remote_state.tools.outputs
  db   = data.terraform_remote_state.data.outputs
  eks  = data.terraform_remote_state.eks.outputs

  manifest_repo_url = "${local.tool.gitlab_internal_url}/${var.manifest_repo_path}.git"

  # 서비스 도메인 2개 (2026-12-06). 채널계 = 피해자 고객 웹, 업무계 = 직원 심사 웹
  #   env.tfvars 에 channel_domain 이 없으면 예전처럼 app.<domain> 하나로 동작
  channel_fqdn     = var.channel_domain != "" ? var.channel_domain : "${var.app_hostname}.${var.domain}"
  work_fqdn        = var.work_domain
  channel_cert_arn = try(local.sec.app_certificate_arns["channel"], local.sec.certificate_arn)
  work_cert_arn    = try(local.sec.app_certificate_arns["work"], "")
  app_fqdn         = local.channel_fqdn # 대시보드·자산 목록의 "앱" 링크
}

# ---------------------------------------------------------------------------
# 영구 비밀값 읽기
# ---------------------------------------------------------------------------
data "aws_secretsmanager_secret_version" "argocd_admin" {
  secret_id = local.sec.argocd_admin_secret_arn
}

data "aws_secretsmanager_secret_version" "grafana_admin" {
  secret_id = local.sec.grafana_admin_secret_arn
}

data "aws_secretsmanager_secret_version" "argocd_repo" {
  count     = var.enable_argocd_repo ? 1 : 0
  secret_id = local.sec.argocd_repo_secret_arn
}

data "aws_secretsmanager_secret_version" "db_master" {
  secret_id = local.db.db_master_secret_arn
}

# 앱 전용 DB 계정 (withwon_app). 최초 1회 수동으로 만들어 Secrets Manager 에 저장해 둔 값
#   {"username":"withwon_app","password":"..."}   (2026-11-26 relief_app → withwon_app 교체)
data "aws_secretsmanager_secret_version" "db_app" {
  secret_id = "${local.prefix}/db/app"
}

# 백엔드 API 키 (JWT 는 Terraform 이 생성, CLOVA·Claude 키는 사람이 1회 채운다) — 20-security apps.tf
data "aws_secretsmanager_secret_version" "backend_api" {
  secret_id = local.sec.backend_api_secret_arn
}

# 로그 서버(OpenSearch)에 로그를 쓸 Fluent Bit 계정 비번
data "aws_secretsmanager_secret_version" "opensearch_fluentbit" {
  secret_id = local.sec.opensearch_fluentbit_secret_arn
}

# 알림 웹훅 URL (값은 사람이 1회 넣는다)
data "aws_secretsmanager_secret_version" "alert_webhook" {
  count     = var.enable_alert_webhook ? 1 : 0
  secret_id = local.sec.alert_webhook_secret_arn
}

locals {
  argocd_admin = jsondecode(data.aws_secretsmanager_secret_version.argocd_admin.secret_string)
  db_master    = jsondecode(data.aws_secretsmanager_secret_version.db_master.secret_string)
  db_app       = jsondecode(data.aws_secretsmanager_secret_version.db_app.secret_string)
  backend_api  = jsondecode(data.aws_secretsmanager_secret_version.backend_api.secret_string)
  db_jdbc_url  = "jdbc:mysql://${local.db.db_address}:${local.db.db_port}/${var.backend_db_name}?sslMode=REQUIRED&connectionTimeZone=Asia/Seoul&characterEncoding=UTF-8"
  argocd_repo  = var.enable_argocd_repo ? jsondecode(data.aws_secretsmanager_secret_version.argocd_repo[0].secret_string) : { username = "", password = "" }

  # enable_argocd_repo=false 면 빈 맵이 된다
  #   password 는 argocd.tf 에서 set_sensitive 로 따로 넣는다 → values 에는 password 를 뺀 맵만
  argocd_repositories_public = {
    for name, repo in local.argocd_repositories : name => { for k, v in repo : k => v if k != "password" }
  }
  argocd_repositories = {
    for name, repo in {
      manifest-repo = {
        url      = local.manifest_repo_url
        type     = "git"
        username = local.argocd_repo.username
        password = local.argocd_repo.password
      }
    } : name => repo if var.enable_argocd_repo
  }
}
