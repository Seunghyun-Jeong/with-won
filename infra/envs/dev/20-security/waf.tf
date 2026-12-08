# ===========================================================================
# WAF (2026-12-07 작성, 2026-12-08 적용) — 채널 ALB · 업무 ALB 앞단 웹 방화벽
#
#   ACL 2개: channel(피해자 웹, 전체 공개) / work(직원 웹, 허용 IP + WAF 한 겹 더)
#   GitLab ALB 는 붙이지 않는다 → 허용 IP 만 열려 있고, git push · CI 큰 요청이 규칙에 걸리기 쉬움
#
#   연결: ALB 는 LB Controller 가 만든다 → manifest-repo ingress.yaml 의
#         alb.ingress.kubernetes.io/wafv2-acl-arn 어노테이션으로 붙는다
#         ./scripts/waf-attach.sh 가 이 레이어의 output(waf_acl_arns)을 읽어 두 Ingress 에 넣는다
#   생성: infra.sh up 이 20-security 를 먼저 apply 하므로 up 때 같이 만들어진다 (down 때는 안 지워짐)
#
#   규칙 (우선순위 순)
#     0 로그인 요청 제한  같은 IP 가 5분에 waf_login_rate_limit 번 넘게 로그인 시도 → 차단
#     1 IP 평판           AWS 가 아는 악성 IP · 봇
#     2 공통 규칙         XSS · 경로 조작 등. SizeRestrictions_BODY(본문 8KB 초과)는 Count 로 뺀다
#                         → 증빙 서류 업로드(최대 20MB)가 막히지 않게
#     3 알려진 악성 입력  Log4Shell 같은 알려진 공격 패턴
#     4 SQL 인젝션
#
#   waf_mode = "count" : 막지 않고 기록만 (처음 켤 때 — 오탐 확인용)
#   waf_mode = "block" : 실제 차단. 로그에서 정상 요청이 안 걸리는 걸 본 뒤 바꾼다
#
#   로그: CloudWatch aws-waf-logs-a3-dev-<channel|work> (이름이 aws-waf-logs- 로 시작해야 함)
#         Authorization · Cookie 헤더는 가려서 남긴다 (토큰 노출 방지)
#   비용: ACL 2개 × (월 $5 + 규칙 5개 × $1) + 요청 100만 건당 $0.6 ≈ 월 $20 남짓
#         20-security 는 down 때 지우지 않는 레이어라 상시 과금된다
# ===========================================================================

variable "waf_mode" {
  description = "count = 기록만 (처음) / block = 실제 차단"
  type        = string
  default     = "count"

  validation {
    condition     = contains(["count", "block"], var.waf_mode)
    error_message = "waf_mode 는 count 또는 block"
  }
}

variable "waf_login_rate_limit" {
  description = "같은 IP 가 5분 동안 로그인 API 를 이 횟수보다 많이 부르면 차단 (AWS 최소값 10)"
  type        = number
  default     = 20
}

locals {
  waf_block = var.waf_mode == "block"

  waf_acls = {
    channel = { login_path = "/api/v1/auth/customer/login" }
    work    = { login_path = "/api/v1/auth/employee/login" }
  }

  # 우선순위 1~4 의 AWS 관리형 규칙 그룹
  waf_managed = [
    { priority = 1, name = "AWSManagedRulesAmazonIpReputationList", count_rules = [] },
    { priority = 2, name = "AWSManagedRulesCommonRuleSet", count_rules = ["SizeRestrictions_BODY"] },
    { priority = 3, name = "AWSManagedRulesKnownBadInputsRuleSet", count_rules = [] },
    { priority = 4, name = "AWSManagedRulesSQLiRuleSet", count_rules = [] },
  ]
}

resource "aws_wafv2_web_acl" "apps" {
  for_each = local.waf_acls

  name        = "${local.prefix}-${each.key}-waf"
  description = "${each.key} ALB mode ${var.waf_mode}" # WAF 설명엔 괄호를 못 쓴다
  scope       = "REGIONAL"

  default_action {
    allow {}
  }

  # 0) 로그인 요청 제한
  rule {
    name     = "login-rate-limit"
    priority = 0

    action {
      dynamic "block" {
        for_each = local.waf_block ? [1] : []
        content {}
      }
      dynamic "count" {
        for_each = local.waf_block ? [] : [1]
        content {}
      }
    }

    statement {
      rate_based_statement {
        limit                 = var.waf_login_rate_limit
        aggregate_key_type    = "IP"
        evaluation_window_sec = 300

        scope_down_statement {
          byte_match_statement {
            search_string         = each.value.login_path
            positional_constraint = "EXACTLY"

            field_to_match {
              uri_path {}
            }

            text_transformation {
              priority = 0
              type     = "NONE"
            }
          }
        }
      }
    }

    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "${local.prefix}-${each.key}-login-rate-limit"
      sampled_requests_enabled   = true
    }
  }

  # 1~4) AWS 관리형 규칙
  dynamic "rule" {
    for_each = local.waf_managed
    content {
      name     = rule.value.name
      priority = rule.value.priority

      override_action {
        dynamic "none" {
          for_each = local.waf_block ? [1] : []
          content {}
        }
        dynamic "count" {
          for_each = local.waf_block ? [] : [1]
          content {}
        }
      }

      statement {
        managed_rule_group_statement {
          vendor_name = "AWS"
          name        = rule.value.name

          dynamic "rule_action_override" {
            for_each = rule.value.count_rules
            content {
              name = rule_action_override.value
              action_to_use {
                count {}
              }
            }
          }
        }
      }

      visibility_config {
        cloudwatch_metrics_enabled = true
        metric_name                = "${local.prefix}-${each.key}-${rule.value.name}"
        sampled_requests_enabled   = true
      }
    }
  }

  visibility_config {
    cloudwatch_metrics_enabled = true
    metric_name                = "${local.prefix}-${each.key}-waf"
    sampled_requests_enabled   = true
  }
}

# WAF 로그 (이름이 반드시 aws-waf-logs- 로 시작)
resource "aws_cloudwatch_log_group" "waf" {
  for_each = local.waf_acls

  name              = "aws-waf-logs-${local.prefix}-${each.key}"
  retention_in_days = var.log_retention_days
}

resource "aws_wafv2_web_acl_logging_configuration" "apps" {
  for_each = local.waf_acls

  resource_arn            = aws_wafv2_web_acl.apps[each.key].arn
  log_destination_configs = [aws_cloudwatch_log_group.waf[each.key].arn]

  # 로그인 토큰 · 세션이 로그에 남지 않게
  redacted_fields {
    single_header {
      name = "authorization"
    }
  }
  redacted_fields {
    single_header {
      name = "cookie"
    }
  }
}
