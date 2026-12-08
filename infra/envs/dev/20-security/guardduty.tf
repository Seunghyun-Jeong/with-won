# ===========================================================================
# GuardDuty (2026-12-08) — 위협 탐지 + A3 Alerts(Slack) 알림
#
#   탐지: 계정 · 리전 단위 서비스. 로그를 AWS 가 밖에서 분석하므로 DB · 서버 재시작이나 에이전트 설치가 없다
#     - 기본       : CloudTrail · VPC 흐름 · DNS 로그 → 악성 IP 통신, 자격 증명 오용, 크립토마이닝 등
#     - RDS 보호   : RDS 로그인 이벤트 → 무작위 대입(12/07 에 손으로 찾은 514회 같은 것) · 이상 로그인
#     - EKS 감사   : 쿠버네티스 감사 로그 → 익명 접근, 위험한 권한 생성 등
#     - S3 보호    : S3 데이터 이벤트 → 증빙 버킷 이상 접근
#   알림: GuardDuty → EventBridge 규칙(심각도 · A3 리소스만) → API 목적지 → Slack 웹훅 (Lambda 없음)
#     - 웹훅 주소는 Alertmanager 와 같은 Secrets Manager a3-dev/alertmanager/webhook → 같은 A3 Alerts 채널
#     - 20-security 는 down 때 안 지워짐 → 클러스터가 꺼진 밤에도 탐지 · 알림 동작
#
#   ⚠ 공유 계정 주의: GuardDuty 탐지기는 "계정 · 리전에 1개"다. 다른 팀이 이미 켰으면 새로 만들 수 없다
#     → 적용 전에 확인:  aws guardduty list-detectors --region ap-northeast-2
#        ID 가 나오면 terraform.tfvars 에 guardduty_manage_detector = false (기존 탐지기 사용, 알림만 추가)
#     → 탐지 범위 · 비용도 계정 전체 기준. 알림은 A3 리소스(a3- 이름 · Team=A3 태그 · A3_ 사용자)만 거른다
#   비용: 처음 30일 무료 체험, 이후 분석한 로그 양만큼 (dev 규모는 작음)
# ===========================================================================

variable "enable_guardduty" {
  description = "GuardDuty 탐지 + Slack 알림"
  type        = bool
  default     = true
}

variable "guardduty_manage_detector" {
  description = "true = 탐지기를 이 레이어가 만든다 / false = 계정에 이미 있는 탐지기를 쓰고 알림만 붙인다"
  type        = bool
  default     = true
}

variable "guardduty_alert_min_severity" {
  description = "이 값 이상만 Slack 으로 (GuardDuty 심각도: 낮음 1~3.9 / 중간 4~6.9 / 높음 7~8.9 / 치명 9~10)"
  type        = number
  default     = 4
}

variable "guardduty_alert_all_resources" {
  description = "true = A3 리소스 거르기를 끈다. 샘플 탐지(create-sample-findings)로 Slack 연결을 시험할 때만 잠깐"
  type        = bool
  default     = false
}

locals {
  gd_on     = var.enable_guardduty
  gd_create = local.gd_on && var.guardduty_manage_detector
}

# ---------------------------------------------------------------------------
# 탐지기
# ---------------------------------------------------------------------------
resource "aws_guardduty_detector" "main" {
  count = local.gd_create ? 1 : 0

  enable                       = true
  finding_publishing_frequency = "FIFTEEN_MINUTES" # 같은 탐지의 "갱신" 주기. 새 탐지는 바로 EventBridge 로 나간다
}

data "aws_guardduty_detector" "existing" {
  count = local.gd_on && !var.guardduty_manage_detector ? 1 : 0
}

locals {
  gd_detector_id = local.gd_create ? aws_guardduty_detector.main[0].id : (local.gd_on ? data.aws_guardduty_detector.existing[0].id : "")
}

# 보호 기능 — 탐지기를 우리가 만들 때만 켠다 (남의 탐지기 설정은 건드리지 않는다)
resource "aws_guardduty_detector_feature" "main" {
  for_each = local.gd_create ? toset(["RDS_LOGIN_EVENTS", "EKS_AUDIT_LOGS", "S3_DATA_EVENTS"]) : toset([])

  detector_id = aws_guardduty_detector.main[0].id
  name        = each.value
  status      = "ENABLED"
}

# ---------------------------------------------------------------------------
# 알림: EventBridge → Slack (A3 Alerts)
# ---------------------------------------------------------------------------
data "aws_secretsmanager_secret_version" "alert_webhook_gd" {
  count     = local.gd_on ? 1 : 0
  secret_id = aws_secretsmanager_secret.alert_webhook.id
}

resource "aws_cloudwatch_event_rule" "guardduty" {
  count       = local.gd_on ? 1 : 0
  name        = "${local.prefix}-guardduty-alert"
  description = "GuardDuty severity >= ${var.guardduty_alert_min_severity}, A3 resources only, to Slack"

  event_pattern = jsonencode({
    source        = ["aws.guardduty"]
    "detail-type" = ["GuardDuty Finding"]
    # 조건식(? :)은 양쪽 객체 모양이 달라 타입 에러 → 0개 또는 1개짜리 목록을 펼쳐 merge
    detail = merge(local.gd_severity, [for f in [local.gd_a3_only] : f if !var.guardduty_alert_all_resources]...)
  })
}

locals {
  gd_severity = { severity = [{ numeric = [">=", var.guardduty_alert_min_severity] }] }
  # 공유 계정이라 A3 리소스에 대한 탐지만 보낸다 (하나라도 맞으면 통과)
  gd_a3_only = {
    "$or" = [
      { resource = { rdsDbInstanceDetails = { dbInstanceIdentifier = [{ prefix = "${var.team}-" }] } } },
      { resource = { eksClusterDetails = { name = [{ prefix = "${var.team}-" }] } } },
      { resource = { s3BucketDetails = { name = [{ prefix = "${var.team}-" }] } } },
      { resource = { instanceDetails = { tags = { key = ["Team"], value = [upper(var.team)] } } } },
      { resource = { accessKeyDetails = { userName = [{ prefix = "${upper(var.team)}_" }] } } },
    ]
  }
}

# Slack 웹훅은 인증이 필요 없지만, API 목적지는 연결(Connection)에 인증 방식이 꼭 있어야 해서 쓰지 않는 헤더를 넣는다
resource "aws_cloudwatch_event_connection" "slack" {
  count              = local.gd_on ? 1 : 0
  name               = "${local.prefix}-slack-webhook"
  authorization_type = "API_KEY"

  auth_parameters {
    api_key {
      key   = "x-a3-unused"
      value = "unused"
    }
  }
}

resource "aws_cloudwatch_event_api_destination" "slack" {
  count                            = local.gd_on ? 1 : 0
  name                             = "${local.prefix}-slack-webhook"
  connection_arn                   = aws_cloudwatch_event_connection.slack[0].arn
  invocation_endpoint              = data.aws_secretsmanager_secret_version.alert_webhook_gd[0].secret_string
  http_method                      = "POST"
  invocation_rate_limit_per_second = 1
}

resource "aws_iam_role" "guardduty_alert" {
  count = local.gd_on ? 1 : 0
  name  = "${local.prefix}-guardduty-alert"

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "events.amazonaws.com" }
      Action    = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = data.aws_caller_identity.current.account_id } }
    }]
  })
}

resource "aws_iam_role_policy" "guardduty_alert" {
  count = local.gd_on ? 1 : 0
  name  = "invoke-slack-destination"
  role  = aws_iam_role.guardduty_alert[0].id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = "events:InvokeApiDestination"
      Resource = aws_cloudwatch_event_api_destination.slack[0].arn
    }]
  })
}

resource "aws_cloudwatch_event_target" "guardduty_slack" {
  count     = local.gd_on ? 1 : 0
  rule      = aws_cloudwatch_event_rule.guardduty[0].name
  target_id = "slack"
  arn       = aws_cloudwatch_event_api_destination.slack[0].arn
  role_arn  = aws_iam_role.guardduty_alert[0].arn

  # 따옴표가 들어갈 수 있는 자유 문장(title · description)은 넣지 않는다 → JSON 이 깨지지 않게
  # 심각도 · 종류 · 대상 종류 · 탐지 ID 만 넣고, 자세한 내용은 콘솔 링크로
  input_transformer {
    input_paths = {
      severity = "$.detail.severity"
      type     = "$.detail.type"
      resource = "$.detail.resource.resourceType"
      region   = "$.region"
      id       = "$.detail.id"
    }
    input_template = <<-EOT
      {"text": ":shield: *GuardDuty* [심각도 <severity>] `<type>`\n대상: <resource>\nhttps://<region>.console.aws.amazon.com/guardduty/home?region=<region>#/findings?macros=current&fId=<id>"}
    EOT
  }

  retry_policy {
    maximum_retry_attempts       = 3
    maximum_event_age_in_seconds = 3600
  }
}
