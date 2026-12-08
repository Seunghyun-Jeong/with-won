variable "power" {
  description = "infra.sh 가 넘긴다. false 면 툴 EC2 stop + GitLab ALB 삭제"
  type        = bool
  default     = true
}

variable "instance_type" {
  type    = string
  default = "t3.xlarge"
}

variable "data_volume_size" {
  type    = number
  default = 100
}

variable "gitlab_hostname" {
  description = "gitlab.<domain> 의 앞부분"
  type        = string
  default     = "gitlab"
}

# 이미지 태그는 Docker Hub 에서 확인한 정확한 버전으로 고정한다 (latest 금지)
variable "gitlab_version" {
  type = string
}

variable "runner_version" {
  type = string
}

variable "sonarqube_version" {
  type = string
}

variable "postgres_version" {
  type    = string
  default = "17"
}

# ---- 로그 서버 (OpenSearch + Dashboards) — 2026-11-25 추가 ----
variable "logs_instance_type" {
  description = "OpenSearch(힙 2GB) + Dashboards 가 같이 뜨므로 메모리 8GB 급"
  type        = string
  default     = "t3.large"
}

variable "logs_data_volume_size" {
  description = "로그 보관용 EBS (GB). 30일 지나면 ISM 이 자동 삭제"
  type        = number
  default     = 30
}

variable "opensearch_version" {
  description = "opensearchproject/opensearch 와 opensearch-dashboards 를 같은 버전으로 (latest 금지)"
  type        = string
}

variable "opensearch_heap" {
  type    = string
  default = "2g"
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
  net        = data.terraform_remote_state.network.outputs
  sec        = data.terraform_remote_state.security.outputs
  account_id = data.aws_caller_identity.current.account_id
  gitlab_fqdn = "${var.gitlab_hostname}.${var.domain}"
}

# ===========================================================================
# IAM — SSM 접속, GitLab root 비번 읽기, Runner 의 ECR push
# ===========================================================================
data "aws_iam_policy_document" "assume_ec2" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "tools" {
  name               = "${local.prefix}-tools"
  assume_role_policy = data.aws_iam_policy_document.assume_ec2.json
}

resource "aws_iam_role_policy_attachment" "ssm" {
  role       = aws_iam_role.tools.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

data "aws_iam_policy_document" "tools" {
  statement {
    sid       = "ReadGitlabRootPassword"
    actions   = ["secretsmanager:GetSecretValue"]
    resources = [local.sec.gitlab_root_secret_arn]
  }

  statement {
    sid       = "EcrAuth"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid = "EcrPushPull"
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:BatchGetImage",
      "ecr:CompleteLayerUpload",
      "ecr:DescribeImages",
      "ecr:DescribeRepositories",
      "ecr:GetDownloadUrlForLayer",
      "ecr:InitiateLayerUpload",
      "ecr:PutImage",
      "ecr:UploadLayerPart",
    ]
    resources = ["arn:aws:ecr:${var.region}:${local.account_id}:repository/${local.prefix}-*"]
  }

  # CI 가 이미지 빌드마다 만든 SBOM 을 올린다 (버킷은 30-data, 이름 규칙으로 참조)
  statement {
    sid       = "SbomUpload"
    actions   = ["s3:PutObject"]
    resources = ["arn:aws:s3:::${local.prefix}-sbom-${local.account_id}/apps/*"]
  }

  statement {
    sid       = "SbomKms"
    actions   = ["kms:GenerateDataKey", "kms:Encrypt"]
    resources = [local.sec.kms_key_arn]
  }
}

resource "aws_iam_role_policy" "tools" {
  name   = "${local.prefix}-tools"
  role   = aws_iam_role.tools.id
  policy = data.aws_iam_policy_document.tools.json
}

resource "aws_iam_instance_profile" "tools" {
  name = "${local.prefix}-tools"
  role = aws_iam_role.tools.name
}

# ===========================================================================
# 툴 EC2 (+ 데이터 EBS, 전원 상태)
# ===========================================================================
module "tools" {
  source = "../../../modules/tools-server"

  name                 = "${local.prefix}-tools"
  subnet_id            = local.net.app_subnet_ids[0]
  security_group_ids   = [local.sec.tools_sg_id]
  instance_type        = var.instance_type
  data_volume_size     = var.data_volume_size
  kms_key_arn          = local.sec.kms_key_arn
  iam_instance_profile = aws_iam_instance_profile.tools.name
  power                = var.power

  user_data = templatefile("${path.module}/templates/user-data.sh.tftpl", {
    region                 = var.region
    gitlab_root_secret_arn = local.sec.gitlab_root_secret_arn
    gitlab_external_url    = "https://${local.gitlab_fqdn}"
    gitlab_version         = var.gitlab_version
    runner_version         = var.runner_version
    sonarqube_version      = var.sonarqube_version
    postgres_version       = var.postgres_version
  })
}

# 사설 주소: VPC 안(ArgoCD, 노드)에서 gitlab.a3.internal 로 접근. 영구 유지.
resource "aws_route53_record" "gitlab_internal" {
  zone_id = local.net.private_zone_id
  name    = "gitlab.${local.net.private_zone_name}"
  type    = "A"
  ttl     = 60
  records = [module.tools.private_ip]
}

# ===========================================================================
# GitLab ALB + 공개 DNS (power=false 면 삭제)
# ===========================================================================
resource "aws_lb" "gitlab" {
  count = var.power ? 1 : 0

  name               = "${local.prefix}-gitlab"
  load_balancer_type = "application"
  internal           = false
  security_groups    = [local.sec.alb_gitlab_sg_id]
  subnets            = local.net.public_subnet_ids
  idle_timeout       = 300
}

resource "aws_lb_target_group" "gitlab" {
  name     = "${local.prefix}-gitlab"
  port     = 80
  protocol = "HTTP"
  vpc_id   = local.net.vpc_id

  health_check {
    path                = "/users/sign_in"
    matcher             = "200-399"
    interval            = 30
    healthy_threshold   = 2
    unhealthy_threshold = 5
  }
}

resource "aws_lb_target_group_attachment" "gitlab" {
  target_group_arn = aws_lb_target_group.gitlab.arn
  target_id        = module.tools.instance_id
  port             = 80
}

resource "aws_lb_listener" "gitlab_http" {
  count = var.power ? 1 : 0

  load_balancer_arn = aws_lb.gitlab[0].arn
  port              = 80
  protocol          = "HTTP"

  default_action {
    type = "redirect"
    redirect {
      port        = "443"
      protocol    = "HTTPS"
      status_code = "HTTP_301"
    }
  }
}

resource "aws_lb_listener" "gitlab_https" {
  count = var.power ? 1 : 0

  load_balancer_arn = aws_lb.gitlab[0].arn
  port              = 443
  protocol          = "HTTPS"
  ssl_policy        = "ELBSecurityPolicy-TLS13-1-2-2021-06"
  certificate_arn   = local.sec.certificate_arn

  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.gitlab.arn
  }
}

resource "aws_route53_record" "gitlab_public" {
  count = var.power ? 1 : 0

  zone_id = local.sec.public_zone_id
  name    = local.gitlab_fqdn
  type    = "A"

  alias {
    name                   = aws_lb.gitlab[0].dns_name
    zone_id                = aws_lb.gitlab[0].zone_id
    evaluate_target_health = false
  }
}

# ===========================================================================
# 로그 서버 EC2 — OpenSearch + OpenSearch Dashboards (2026-11-25 추가)
#   멘토링 구조(Fluent Bit → 로그 저장소 → 로그 전용 화면)를 축소해서 구현.
#   모니터링(Grafana)과 분리: 앱 클러스터가 지워져도, 운영자가 클러스터를 건드려도 로그는 여기 남는다.
#   툴 EC2 와 같은 모듈 → 데이터 EBS 영구 보관(prevent_destroy), power 로 매일 stop/start
# ===========================================================================
resource "aws_iam_role" "logs" {
  name               = "${local.prefix}-logs"
  assume_role_policy = data.aws_iam_policy_document.assume_ec2.json
}

resource "aws_iam_role_policy_attachment" "logs_ssm" {
  role       = aws_iam_role.logs.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

# 로그 서버는 자기 계정 비번 2개만 읽을 수 있다 (ECR·GitLab 비번 등 다른 권한 없음)
data "aws_iam_policy_document" "logs" {
  statement {
    sid     = "ReadOpenSearchPasswords"
    actions = ["secretsmanager:GetSecretValue"]
    resources = [
      local.sec.opensearch_admin_secret_arn,
      local.sec.opensearch_fluentbit_secret_arn,
    ]
  }
}

resource "aws_iam_role_policy" "logs" {
  name   = "${local.prefix}-logs"
  role   = aws_iam_role.logs.id
  policy = data.aws_iam_policy_document.logs.json
}

resource "aws_iam_instance_profile" "logs" {
  name = "${local.prefix}-logs"
  role = aws_iam_role.logs.name
}

module "logs" {
  source = "../../../modules/tools-server"

  name                 = "${local.prefix}-logs"
  subnet_id            = local.net.app_subnet_ids[0]
  security_group_ids   = [local.sec.logs_sg_id]
  instance_type        = var.logs_instance_type
  data_volume_size     = var.logs_data_volume_size
  kms_key_arn          = local.sec.kms_key_arn
  iam_instance_profile = aws_iam_instance_profile.logs.name
  power                = var.power

  user_data = templatefile("${path.module}/templates/logs-user-data.sh.tftpl", {
    region                          = var.region
    opensearch_admin_secret_arn     = local.sec.opensearch_admin_secret_arn
    opensearch_fluentbit_secret_arn = local.sec.opensearch_fluentbit_secret_arn
    opensearch_version              = var.opensearch_version
    opensearch_heap                 = var.opensearch_heap
  })
}

# Fluent Bit 이 쓰는 사설 주소: https://logs.a3.internal:9200
resource "aws_route53_record" "logs_internal" {
  zone_id = local.net.private_zone_id
  name    = "logs.${local.net.private_zone_name}"
  type    = "A"
  ttl     = 60
  records = [module.logs.private_ip]
}

# ===========================================================================
# 툴 EC2 도커 자동 정리 (2026-12-06) — CI 빌드 이미지·빌드 캐시가 루트 디스크를 채우는 것 방지
#   Systems Manager 가 6시간마다 툴 EC2 에서 실행 (서버에 따로 설치할 것 없음, 꺼져 있으면 켜질 때 다음 주기에)
#   지우는 것: 6시간 넘게 안 쓴 이미지·빌드 캐시. 돌고 있는 GitLab·Runner·SonarQube 이미지와 /data 는 그대로
#   즉시 실행: aws ssm start-associations-once --association-ids $(terraform output -raw docker_cleanup_association_id)
# ===========================================================================
resource "aws_ssm_association" "docker_cleanup" {
  name                = "AWS-RunShellScript"
  association_name    = "${local.prefix}-tools-docker-cleanup"
  schedule_expression = "rate(6 hours)"
  compliance_severity = "LOW"

  targets {
    key    = "InstanceIds"
    values = [module.tools.instance_id]
  }

  parameters = {
    commands = join("\n", [
      "set -e",
      "echo before: $(df -h / | tail -1)",
      "docker image prune -af --filter until=6h",
      "docker builder prune -af --filter until=6h",
      "docker container prune -f --filter until=6h",
      "echo after: $(df -h / | tail -1)",
    ])
  }
}
