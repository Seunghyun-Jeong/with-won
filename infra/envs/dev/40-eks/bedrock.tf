# ===========================================================================
# Bedrock 서버리스 LLM — SBOM 에이전트용 (2026-11-30)
#   왜 Bedrock: GPU 한도 0 → 로컬 vLLM 대신 토큰당 과금 서버리스. 쓴 만큼만 돈이 나감
#   경로   : 보안 에이전트 파드 → VPC 인터페이스 엔드포인트(bedrock-runtime) → Bedrock  (NAT·인터넷 안 거침)
#   권한   : 보안 에이전트(secops/sbom-agent) Pod Identity 에 아래 추론 프로필만 InvokeModel 허용
#   보내는 것: CVE 공개 정보 + 패키지 이름·버전만. SBOM 원본 통째로 보내지 않는다
#   모델 바꾸기: terraform.tfvars 의 bedrock_models 값만 수정 → 40-eks, 45-platform 순서로 apply
# ===========================================================================
variable "bedrock_models" {
  description = <<-EOT
    역할별 추론 프로필 ID (서울에서 aws bedrock list-inference-profiles 로 확인).
    접두사 global. / apac. 등은 '교차 리전 추론' — 앞부분을 뗀 나머지가 기반 모델 ID
  EOT
  type        = map(string)
  default     = {}
}

variable "enable_bedrock_endpoint" {
  description = "bedrock-runtime VPC 엔드포인트 (AZ당 시간 과금 → down 때 같이 지워진다)"
  type        = bool
  default     = true
}

locals {
  account_id = data.aws_caller_identity.current.account_id

  # "global.amazon.nova-2-lite-v1:0" → profile ARN + 기반 모델 ID "amazon.nova-2-lite-v1:0"
  bedrock_profiles = {
    for k, p in var.bedrock_models : k => {
      id          = p
      arn         = "arn:aws:bedrock:${var.region}:${local.account_id}:inference-profile/${p}"
      model       = regex("^(?:global|apac|us|eu|jp|au|ca)\\.(.+)$", p)[0]
      is_global   = startswith(p, "global.")
    }
  }
}

# ---------------------------------------------------------------------------
# 에이전트 IAM — 정해 둔 추론 프로필로만 모델 호출 가능
#   1) 서울의 추론 프로필
#   2) 기반 모델 (서울 + 프로필이 보내는 목적지 리전) — 반드시 그 프로필을 통해서만
#   3) global 프로필이면 리전 없는 모델 ARN 도 필요 (aws:RequestedRegion = unspecified)
# ---------------------------------------------------------------------------
data "aws_iam_policy_document" "agent_bedrock" {
  count = length(var.bedrock_models) > 0 ? 1 : 0

  statement {
    sid       = "InvokeViaProfile"
    actions   = ["bedrock:InvokeModel", "bedrock:InvokeModelWithResponseStream"]
    resources = [for p in local.bedrock_profiles : p.arn]
  }

  dynamic "statement" {
    for_each = local.bedrock_profiles
    content {
      sid       = "Model${title(replace(statement.key, "/[^a-zA-Z0-9]/", ""))}"
      actions   = ["bedrock:InvokeModel", "bedrock:InvokeModelWithResponseStream"]
      resources = ["arn:aws:bedrock:*::foundation-model/${statement.value.model}"]
      condition {
        test     = "StringEquals"
        variable = "bedrock:InferenceProfileArn"
        values   = [statement.value.arn]
      }
    }
  }

  dynamic "statement" {
    for_each = { for k, p in local.bedrock_profiles : k => p if p.is_global }
    content {
      sid       = "GlobalModel${title(replace(statement.key, "/[^a-zA-Z0-9]/", ""))}"
      actions   = ["bedrock:InvokeModel", "bedrock:InvokeModelWithResponseStream"]
      resources = ["arn:aws:bedrock:::foundation-model/${statement.value.model}"]
      condition {
        test     = "StringEquals"
        variable = "aws:RequestedRegion"
        values   = ["unspecified"]
      }
      condition {
        test     = "StringEquals"
        variable = "bedrock:InferenceProfileArn"
        values   = [statement.value.arn]
      }
    }
  }
}

resource "aws_iam_policy" "agent_bedrock" {
  count = length(var.bedrock_models) > 0 ? 1 : 0

  name        = "${local.prefix}-agent-bedrock"
  description = "A3 SBOM agent - Bedrock InvokeModel (allowed inference profiles only)"
  policy      = data.aws_iam_policy_document.agent_bedrock[0].json
}

resource "aws_iam_role_policy_attachment" "agent_bedrock" {
  count = length(var.bedrock_models) > 0 ? 1 : 0

  role       = module.secops_pod_identity.iam_role_name
  policy_arn = aws_iam_policy.agent_bedrock[0].arn
}

# ---------------------------------------------------------------------------
# VPC 인터페이스 엔드포인트 — 파드가 NAT 대신 VPC 안에서 Bedrock 호출
#   private DNS 켜서 SDK 기본 주소(bedrock-runtime.ap-northeast-2.amazonaws.com)가 그대로 여기로 온다
# ---------------------------------------------------------------------------
resource "aws_security_group" "bedrock_endpoint" {
  count = var.enable_bedrock_endpoint ? 1 : 0

  name        = "${local.prefix}-bedrock-endpoint"
  description = "A3 bedrock-runtime VPC endpoint - HTTPS from VPC"
  vpc_id      = local.net.vpc_id

  ingress {
    description = "HTTPS from VPC"
    from_port   = 443
    to_port     = 443
    protocol    = "tcp"
    cidr_blocks = [local.net.vpc_cidr]
  }

  tags = { Name = "${local.prefix}-bedrock-endpoint" }
}

data "aws_iam_policy_document" "bedrock_endpoint" {
  statement {
    sid       = "OwnAccountInvokeOnly"
    actions   = ["bedrock:InvokeModel", "bedrock:InvokeModelWithResponseStream"]
    resources = ["*"]
    principals {
      type        = "AWS"
      identifiers = ["*"]
    }
    condition {
      test     = "StringEquals"
      variable = "aws:PrincipalAccount"
      values   = [local.account_id]
    }
  }
}

resource "aws_vpc_endpoint" "bedrock_runtime" {
  count = var.enable_bedrock_endpoint ? 1 : 0

  vpc_id              = local.net.vpc_id
  service_name        = "com.amazonaws.${var.region}.bedrock-runtime"
  vpc_endpoint_type   = "Interface"
  subnet_ids          = local.net.app_subnet_ids
  security_group_ids  = [aws_security_group.bedrock_endpoint[0].id]
  private_dns_enabled = true
  policy              = data.aws_iam_policy_document.bedrock_endpoint.json

  tags = { Name = "${local.prefix}-bedrock-runtime" }
}
