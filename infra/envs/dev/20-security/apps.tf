# ===========================================================================
# 서비스 도메인 2개 · 업무계 ALB 보안그룹 · 백엔드 API 키 금고 (2026-12-06)
#
#   채널계 volpino.site : 피해자 고객 웹  → 앱 ALB(alb_app, 전체 공개)
#   업무계 withwon.site : 직원 심사 웹    → 업무 ALB(alb_work, employee_allowed_cidrs 만)
#   두 ALB 모두 같은 Istio 입구 게이트웨이로 들어가고, 호스트 이름으로 화면을 나눈다 (manifest-repo HTTPRoute)
#
#   인증서는 도메인마다 따로 (Route 53 존이 다르면 한 장으로 검증할 수 없음) — 도메인 + 와일드카드
#   영구 레이어라 매일 다시 발급하지 않는다
# ===========================================================================
locals {
  app_domains = { for k, d in { channel = var.channel_domain, work = var.work_domain } : k => d if d != "" }

  # 툴 도메인(var.domain)과 같은 서비스 도메인은 main.tf 의 인증서(도메인 + 와일드카드)를 그대로 쓴다
  #   예: domain = work_domain = withwon.site → gitlab.withwon.site 와 withwon.site 가 인증서 한 장
  app_cert_domains = { for k, d in local.app_domains : k => d if d != var.domain }

  # 업무계 허용 IP: 비워 두면 admin_cidrs (내 IP) 와 같다
  employee_cidrs = length(var.employee_allowed_cidrs) > 0 ? var.employee_allowed_cidrs : var.admin_cidrs
}

data "aws_route53_zone" "apps" {
  for_each = local.app_domains

  name         = each.value
  private_zone = false
}

resource "aws_acm_certificate" "apps" {
  for_each = local.app_cert_domains

  domain_name               = each.value
  subject_alternative_names = ["*.${each.value}"]
  validation_method         = "DNS"

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_route53_record" "apps_cert_validation" {
  for_each = {
    for item in flatten([
      for k, cert in aws_acm_certificate.apps : [
        for dvo in cert.domain_validation_options : {
          key    = "${k}:${dvo.domain_name}"
          zone   = k
          name   = dvo.resource_record_name
          type   = dvo.resource_record_type
          record = dvo.resource_record_value
        }
      ]
    ]) : item.key => item
  }

  # 도메인과 와일드카드가 같은 검증 레코드를 쓰므로 덮어쓰기 허용
  allow_overwrite = true
  zone_id         = data.aws_route53_zone.apps[each.value.zone].zone_id
  name            = each.value.name
  type            = each.value.type
  ttl             = 60
  records         = [each.value.record]
}

resource "aws_acm_certificate_validation" "apps" {
  for_each = aws_acm_certificate.apps

  certificate_arn = each.value.arn
  validation_record_fqdns = [
    for key, r in aws_route53_record.apps_cert_validation : r.fqdn if startswith(key, "${each.key}:")
  ]
}

# ---------------------------------------------------------------------------
# 업무계 ALB 보안그룹 — 허용 IP 에서만 80·443 (채널계는 main.tf 의 alb_app, 전체 공개)
#   노드 ← ALB 규칙은 LB Controller 가 자동으로 관리한다 (manage-backend-security-group-rules)
# ---------------------------------------------------------------------------
resource "aws_security_group" "alb_work" {
  name        = "${local.prefix}-alb-work"
  description = "Work (employee) ALB - allowed IPs only"
  vpc_id      = local.net.vpc_id
}

resource "aws_vpc_security_group_ingress_rule" "alb_work" {
  for_each = {
    for pair in setproduct(local.employee_cidrs, ["80", "443"]) :
    "${pair[0]}-${pair[1]}" => { cidr = pair[0], port = tonumber(pair[1]) }
  }

  security_group_id = aws_security_group.alb_work.id
  cidr_ipv4         = each.value.cidr
  from_port         = each.value.port
  to_port           = each.value.port
  ip_protocol       = "tcp"
  description       = "employee allowed"
}

resource "aws_vpc_security_group_egress_rule" "alb_work" {
  security_group_id = aws_security_group.alb_work.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

# ---------------------------------------------------------------------------
# 백엔드 API 키 금고 — a3-dev/relief/backend-api (JSON)
#   JWT 서명 키는 Terraform 이 만들어 넣는다 (64자, 사람이 볼 일 없음)
#   CLOVA·Claude 키는 빈 칸으로 만들고, 사람이 1회 채운다 (README "백엔드 API 키")
#   ignore_changes: 사람이 채운 값을 Terraform 이 다시 빈 칸으로 덮지 않게
#   DB 계정은 여기 없음 → a3-dev/db/app (withwon_app) 을 45-platform 이 그대로 쓴다
# ---------------------------------------------------------------------------
resource "random_password" "backend_jwt" {
  length  = 64
  special = false
}

resource "aws_secretsmanager_secret" "backend_api" {
  name                    = "${local.prefix}/relief/backend-api"
  description             = "WITH WON backend: JWT signing key, CLOVA OCR/Speech, Claude API"
  recovery_window_in_days = 0
}

resource "aws_secretsmanager_secret_version" "backend_api" {
  secret_id = aws_secretsmanager_secret.backend_api.id
  secret_string = jsonencode({
    WITHWON_JWT_SECRET = random_password.backend_jwt.result
    OCR_API_URL        = ""
    OCR_API_KEY        = ""
    SPEECH_API_URL     = ""
    SPEECH_API_KEY     = ""
    ANTHROPIC_API_KEY  = ""
  })

  lifecycle {
    ignore_changes = [secret_string]
  }
}
