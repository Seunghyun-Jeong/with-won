variable "gitlab_allowed_cidrs" {
  description = "GitLab ALB 에 접속을 허용할 IP. 개발 기간 0.0.0.0/0 → 아카데미 IP → [] 순으로 좁힌다"
  type        = list(string)
  default     = ["0.0.0.0/0"]
}

variable "db_dev_cidrs" {
  description = "개발 기간에만: 팀원 PC 에서 RDS(3306) 직접 접속을 허용할 IP 목록. 운영 전환 시 [] (30-data 의 db_dev_public 과 같이 켠다)"
  type        = list(string)
  default     = []
}

variable "enable_cloudtrail" {
  description = "계정에 이미 관리 이벤트 트레일이 있으면 두 번째 트레일부터 유료라 false 로 둘 수 있다"
  type        = bool
  default     = true
}

variable "log_retention_days" {
  type    = number
  default = 90
}

data "terraform_remote_state" "network" {
  backend = "s3"
  config = {
    bucket = var.state_bucket
    key    = "${var.env}/10-network/terraform.tfstate"
    region = var.region
  }
}

locals {
  net        = data.terraform_remote_state.network.outputs
  account_id = data.aws_caller_identity.current.account_id
}

# ===========================================================================
# KMS — 환경당 키 1개 (RDS, EKS Secret, 툴 EC2 디스크, ECR 공용)
# ===========================================================================
resource "aws_kms_key" "main" {
  description             = "${local.prefix} main key"
  enable_key_rotation     = true
  deletion_window_in_days = 7
}

resource "aws_kms_alias" "main" {
  name          = "alias/${local.prefix}-main"
  target_key_id = aws_kms_key.main.key_id
}

# ===========================================================================
# CloudTrail — 관리 이벤트 감사 로그
# ===========================================================================
resource "aws_s3_bucket" "trail" {
  count = var.enable_cloudtrail ? 1 : 0

  bucket        = "${local.prefix}-cloudtrail-${local.account_id}"
  force_destroy = true
}

resource "aws_s3_bucket_public_access_block" "trail" {
  count = var.enable_cloudtrail ? 1 : 0

  bucket                  = aws_s3_bucket.trail[0].id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# CloudTrail 이 KMS 키 정책 없이도 쓸 수 있도록 로그 버킷은 SSE-S3 로 암호화
resource "aws_s3_bucket_server_side_encryption_configuration" "trail" {
  count = var.enable_cloudtrail ? 1 : 0

  bucket = aws_s3_bucket.trail[0].id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_lifecycle_configuration" "trail" {
  count = var.enable_cloudtrail ? 1 : 0

  bucket = aws_s3_bucket.trail[0].id
  rule {
    id     = "expire-logs"
    status = "Enabled"
    filter {}
    expiration {
      days = var.log_retention_days
    }
  }
}

locals {
  trail_name = "${local.prefix}-trail"
  trail_arn  = "arn:aws:cloudtrail:${var.region}:${local.account_id}:trail/${local.trail_name}"
}

resource "aws_s3_bucket_policy" "trail" {
  count = var.enable_cloudtrail ? 1 : 0

  bucket = aws_s3_bucket.trail[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "AWSCloudTrailAclCheck"
        Effect    = "Allow"
        Principal = { Service = "cloudtrail.amazonaws.com" }
        Action    = "s3:GetBucketAcl"
        Resource  = aws_s3_bucket.trail[0].arn
        Condition = { StringEquals = { "aws:SourceArn" = local.trail_arn } }
      },
      {
        Sid       = "AWSCloudTrailWrite"
        Effect    = "Allow"
        Principal = { Service = "cloudtrail.amazonaws.com" }
        Action    = "s3:PutObject"
        Resource  = "${aws_s3_bucket.trail[0].arn}/AWSLogs/${local.account_id}/*"
        Condition = {
          StringEquals = {
            "s3:x-amz-acl"  = "bucket-owner-full-control"
            "aws:SourceArn" = local.trail_arn
          }
        }
      },
      {
        Sid       = "DenyInsecureTransport"
        Effect    = "Deny"
        Principal = "*"
        Action    = "s3:*"
        Resource  = [aws_s3_bucket.trail[0].arn, "${aws_s3_bucket.trail[0].arn}/*"]
        Condition = { Bool = { "aws:SecureTransport" = "false" } }
      }
    ]
  })

  depends_on = [aws_s3_bucket_public_access_block.trail]
}

resource "aws_cloudtrail" "main" {
  count = var.enable_cloudtrail ? 1 : 0

  name                          = local.trail_name
  s3_bucket_name                = aws_s3_bucket.trail[0].id
  include_global_service_events = true
  is_multi_region_trail         = false
  enable_log_file_validation    = true

  depends_on = [aws_s3_bucket_policy.trail]
}

# ===========================================================================
# 보안그룹
#   alb_app    : 쿠버네티스 Ingress 가 만드는 앱 ALB 에 붙인다 (443/80 ← 인터넷)
#   alb_gitlab : GitLab ALB (443/80 ← gitlab_allowed_cidrs)
#   tools      : 툴 EC2 (80 ← GitLab ALB, 80 ← app 서브넷: ArgoCD 가 사설 주소로 clone)
#   logs       : 로그 EC2 (9200 ← app 서브넷: Fluent Bit)
#   rds        : 3306 ← app 서브넷 (EKS 파드, 툴 서버 경유 포트포워딩)
# 노드 ← 앱 ALB 규칙은 LB Controller 가 자동으로 관리한다.
# ===========================================================================
resource "aws_security_group" "alb_app" {
  name        = "${local.prefix}-alb-app"
  description = "App ALB created by Kubernetes Ingress"
  vpc_id      = local.net.vpc_id
}

resource "aws_vpc_security_group_ingress_rule" "alb_app" {
  for_each = toset(["80", "443"])

  security_group_id = aws_security_group.alb_app.id
  cidr_ipv4         = "0.0.0.0/0"
  from_port         = tonumber(each.value)
  to_port           = tonumber(each.value)
  ip_protocol       = "tcp"
}

resource "aws_vpc_security_group_egress_rule" "alb_app" {
  security_group_id = aws_security_group.alb_app.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

resource "aws_security_group" "alb_gitlab" {
  name        = "${local.prefix}-alb-gitlab"
  description = "GitLab ALB"
  vpc_id      = local.net.vpc_id
}

resource "aws_vpc_security_group_ingress_rule" "alb_gitlab" {
  for_each = {
    for pair in setproduct(var.gitlab_allowed_cidrs, ["80", "443"]) :
    "${pair[0]}-${pair[1]}" => { cidr = pair[0], port = tonumber(pair[1]) }
  }

  security_group_id = aws_security_group.alb_gitlab.id
  cidr_ipv4         = each.value.cidr
  from_port         = each.value.port
  to_port           = each.value.port
  ip_protocol       = "tcp"
}

resource "aws_vpc_security_group_egress_rule" "alb_gitlab" {
  security_group_id = aws_security_group.alb_gitlab.id
  cidr_ipv4         = local.net.vpc_cidr
  ip_protocol       = "-1"
}

resource "aws_security_group" "tools" {
  name        = "${local.prefix}-tools"
  description = "Tools EC2 (GitLab, Runner, SonarQube)"
  vpc_id      = local.net.vpc_id
}

resource "aws_vpc_security_group_ingress_rule" "tools_from_alb" {
  security_group_id            = aws_security_group.tools.id
  referenced_security_group_id = aws_security_group.alb_gitlab.id
  from_port                    = 80
  to_port                      = 80
  ip_protocol                  = "tcp"
}

resource "aws_vpc_security_group_ingress_rule" "tools_from_app" {
  for_each = toset(local.net.app_subnet_cidrs)

  security_group_id = aws_security_group.tools.id
  cidr_ipv4         = each.value
  from_port         = 80
  to_port           = 80
  ip_protocol       = "tcp"
}

resource "aws_vpc_security_group_egress_rule" "tools" {
  security_group_id = aws_security_group.tools.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

# 로그 서버 EC2 (OpenSearch). 9200 ← app 서브넷 (EKS 노드의 Fluent Bit) 만.
# Dashboards(5601)는 서버 안 127.0.0.1 에만 열고 SSM 포트 포워딩으로 접속 → 인바운드 규칙 불필요
resource "aws_security_group" "logs" {
  name        = "${local.prefix}-logs"
  description = "Logs EC2 (OpenSearch, OpenSearch Dashboards)"
  vpc_id      = local.net.vpc_id
}

resource "aws_vpc_security_group_ingress_rule" "logs_from_app" {
  for_each = toset(local.net.app_subnet_cidrs)

  security_group_id = aws_security_group.logs.id
  cidr_ipv4         = each.value
  from_port         = 9200
  to_port           = 9200
  ip_protocol       = "tcp"
  description       = "Fluent Bit on EKS nodes"
}

resource "aws_vpc_security_group_egress_rule" "logs" {
  security_group_id = aws_security_group.logs.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

resource "aws_security_group" "rds" {
  name        = "${local.prefix}-rds"
  description = "RDS MySQL"
  vpc_id      = local.net.vpc_id
}

resource "aws_vpc_security_group_ingress_rule" "rds_from_app" {
  for_each = toset(local.net.app_subnet_cidrs)

  security_group_id = aws_security_group.rds.id
  cidr_ipv4         = each.value
  from_port         = 3306
  to_port           = 3306
  ip_protocol       = "tcp"
}

# 개발 기간 전용: 허용한 IP 에서만 3306 직접 접속 (TLS 필수는 30-data 파라미터 그룹에서 강제)
resource "aws_vpc_security_group_ingress_rule" "rds_from_dev" {
  for_each = toset(var.db_dev_cidrs)

  security_group_id = aws_security_group.rds.id
  cidr_ipv4         = each.value
  from_port         = 3306
  to_port           = 3306
  ip_protocol       = "tcp"
  description       = "dev direct access"
}

# ===========================================================================
# ACM 인증서 (도메인 + 와일드카드). 영구 레이어라 매일 다시 발급하지 않는다.
# ===========================================================================
data "aws_route53_zone" "public" {
  name         = var.domain
  private_zone = false
}

resource "aws_acm_certificate" "main" {
  domain_name               = var.domain
  subject_alternative_names = ["*.${var.domain}"]
  validation_method         = "DNS"

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_route53_record" "cert_validation" {
  for_each = {
    for dvo in aws_acm_certificate.main.domain_validation_options : dvo.domain_name => {
      name   = dvo.resource_record_name
      type   = dvo.resource_record_type
      record = dvo.resource_record_value
    }
  }

  # 도메인과 와일드카드가 같은 검증 레코드를 쓰므로 덮어쓰기 허용
  allow_overwrite = true
  zone_id         = data.aws_route53_zone.public.zone_id
  name            = each.value.name
  type            = each.value.type
  ttl             = 60
  records         = [each.value.record]
}

resource "aws_acm_certificate_validation" "main" {
  certificate_arn         = aws_acm_certificate.main.arn
  validation_record_fqdns = [for r in aws_route53_record.cert_validation : r.fqdn]
}

# ===========================================================================
# 영구 비밀값 — 매일 지워지는 클러스터 대신 여기 보관한다
# ===========================================================================
resource "random_password" "gitlab_root" {
  length  = 24
  special = false
}

resource "random_password" "argocd_admin" {
  length  = 24
  special = false
}

resource "random_password" "grafana_admin" {
  length  = 24
  special = false
}

resource "aws_secretsmanager_secret" "gitlab_root" {
  name                    = "${local.prefix}/gitlab/root-password"
  recovery_window_in_days = 0
}

resource "aws_secretsmanager_secret_version" "gitlab_root" {
  secret_id     = aws_secretsmanager_secret.gitlab_root.id
  secret_string = random_password.gitlab_root.result
}

resource "aws_secretsmanager_secret" "argocd_admin" {
  name                    = "${local.prefix}/argocd/admin"
  recovery_window_in_days = 0
}

# 평문 비번 + bcrypt 해시를 같이 보관. bcrypt 는 실행할 때마다 값이 바뀌므로
# 처음 만든 값을 유지한다 (ignore_changes).
resource "aws_secretsmanager_secret_version" "argocd_admin" {
  secret_id = aws_secretsmanager_secret.argocd_admin.id
  secret_string = jsonencode({
    password = random_password.argocd_admin.result
    bcrypt   = bcrypt(random_password.argocd_admin.result)
  })

  lifecycle {
    ignore_changes = [secret_string]
  }
}

resource "aws_secretsmanager_secret" "grafana_admin" {
  name                    = "${local.prefix}/grafana/admin"
  recovery_window_in_days = 0
}

resource "aws_secretsmanager_secret_version" "grafana_admin" {
  secret_id     = aws_secretsmanager_secret.grafana_admin.id
  secret_string = random_password.grafana_admin.result
}

# ArgoCD 가 manifest-repo 를 읽을 GitLab Deploy token.
# 값은 사람이 GitLab 에서 발급해 직접 넣는다 (README 수동 설정 참고):
#   aws secretsmanager put-secret-value --secret-id a3-dev/argocd/repo \
#     --secret-string '{"username":"<deploy-token-user>","password":"<token>"}'
resource "aws_secretsmanager_secret" "argocd_repo" {
  name                    = "${local.prefix}/argocd/repo"
  recovery_window_in_days = 0
}

# (2026-12-06 삭제) 업무용 AI 에이전트(relief-agent) 외부 LLM 키 — AI 는 백엔드 안으로 들어감 → apps.tf backend_api

# ===========================================================================
# 로그 서버(OpenSearch) 계정 — 2026-11-25 추가
#   admin     : 사람이 OpenSearch Dashboards 에 로그인할 때 (./scripts/ui.sh pw)
#   fluentbit : 클러스터의 Fluent Bit 이 로그를 쓸 때. a3-logs-* 인덱스 쓰기 권한만
# OpenSearch 는 대문자·소문자·숫자·특수문자가 모두 든 강한 비번만 받는다.
# 특수문자는 셸·YAML·JSON 어디서도 문제없는 _ - 두 개로 제한.
# ===========================================================================
resource "random_password" "opensearch_admin" {
  length           = 24
  special          = true
  override_special = "_-"
  min_upper        = 2
  min_lower        = 2
  min_numeric      = 2
  min_special      = 2
}

resource "random_password" "opensearch_fluentbit" {
  length           = 24
  special          = true
  override_special = "_-"
  min_upper        = 2
  min_lower        = 2
  min_numeric      = 2
  min_special      = 2
}

resource "aws_secretsmanager_secret" "opensearch_admin" {
  name                    = "${local.prefix}/logs/opensearch-admin"
  recovery_window_in_days = 0
}

resource "aws_secretsmanager_secret_version" "opensearch_admin" {
  secret_id     = aws_secretsmanager_secret.opensearch_admin.id
  secret_string = random_password.opensearch_admin.result
}

resource "aws_secretsmanager_secret" "opensearch_fluentbit" {
  name                    = "${local.prefix}/logs/opensearch-fluentbit"
  recovery_window_in_days = 0
}

resource "aws_secretsmanager_secret_version" "opensearch_fluentbit" {
  secret_id     = aws_secretsmanager_secret.opensearch_fluentbit.id
  secret_string = random_password.opensearch_fluentbit.result
}

# 알림 채널(Discord 또는 Slack) Webhook URL. Terraform 은 빈 칸만 만들고 값은 사람이 1회 넣는다
#   aws secretsmanager put-secret-value --secret-id a3-dev/alertmanager/webhook --secret-string '<웹훅 URL>'
resource "aws_secretsmanager_secret" "alert_webhook" {
  name                    = "${local.prefix}/alertmanager/webhook"
  recovery_window_in_days = 0
}

# ===========================================================================
# EKS 감사 로그 그룹 — 클러스터는 매일 지워지지만 감사 로그는 보관 기간 동안 유지
# (EKS 는 /aws/eks/<클러스터이름>/cluster 로 고정해서 쓴다)
# ===========================================================================
resource "aws_cloudwatch_log_group" "eks_audit" {
  name              = "/aws/eks/${local.prefix}/cluster"
  retention_in_days = var.log_retention_days
}
