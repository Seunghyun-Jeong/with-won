data "aws_caller_identity" "current" {}

# 지금 apply 하는 역할 (assumed-role 세션 → 원래 IAM 역할 ARN, 예: role/A3_user01-terraform)
data "aws_iam_session_context" "current" {
  arn = data.aws_caller_identity.current.arn
}

# state 를 읽고 쓸 수 있는 역할 추가 (예: 나중에 CI 에서 terraform 을 돌리는 역할)
variable "extra_state_principal_arns" {
  type    = list(string)
  default = []
}

locals {
  bucket_name = "a3-finance-tfstate-${data.aws_caller_identity.current.account_id}"

  # state 에는 비밀값(DB·ArgoCD·Grafana 비번 등)이 평문으로 들어가므로 A3 역할만 객체를 읽고 쓰게 한다.
  # 계정 root 는 항상 허용 (정책을 잘못 걸어도 root 로 풀 수 있게)
  state_principal_arns = distinct(concat(
    [data.aws_iam_session_context.current.issuer_arn, "arn:aws:iam::${data.aws_caller_identity.current.account_id}:root"],
    var.extra_state_principal_arns,
  ))
}

# 1. 버킷 본체 (실수로 삭제 방지)
resource "aws_s3_bucket" "tfstate" {
  bucket = local.bucket_name

  lifecycle {
    prevent_destroy = true
  }
}

# 2. 버전 관리 (state가 깨지면 이전 버전으로 복구)
resource "aws_s3_bucket_versioning" "tfstate" {
  bucket = aws_s3_bucket.tfstate.id

  versioning_configuration {
    status = "Enabled"
  }
}

# 3. 저장 시 암호화 (KMS)
resource "aws_s3_bucket_server_side_encryption_configuration" "tfstate" {
  bucket = aws_s3_bucket.tfstate.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "aws:kms"
    }
    bucket_key_enabled = true
  }
}

# 4. 퍼블릭 접근 전면 차단
resource "aws_s3_bucket_public_access_block" "tfstate" {
  bucket                  = aws_s3_bucket.tfstate.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# 5. 전송 시 암호화 강제 (HTTPS만 허용)
resource "aws_s3_bucket_policy" "tfstate" {
  bucket = aws_s3_bucket.tfstate.id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "DenyInsecureTransport"
        Effect    = "Deny"
        Principal = "*"
        Action    = "s3:*"
        Resource  = [aws_s3_bucket.tfstate.arn, "${aws_s3_bucket.tfstate.arn}/*"]
        Condition = { Bool = { "aws:SecureTransport" = "false" } }
      },
      {
        # 공유 계정이라 다른 팀·다른 역할이 A3 state(비밀값 포함)를 읽지 못하게 막는다.
        # 객체(state 파일·잠금 파일)만 막고 버킷 정책 변경은 막지 않는다 → 잘못 걸어도 관리자가 풀 수 있음
        Sid       = "DenyStateObjectsExceptA3"
        Effect    = "Deny"
        Principal = "*"
        Action = [
          "s3:GetObject",
          "s3:GetObjectVersion",
          "s3:PutObject",
          "s3:DeleteObject",
          "s3:DeleteObjectVersion",
        ]
        Resource  = "${aws_s3_bucket.tfstate.arn}/*"
        Condition = { ArnNotLike = { "aws:PrincipalArn" = local.state_principal_arns } }
      },
    ]
  })

  depends_on = [aws_s3_bucket_public_access_block.tfstate]
}

# 6. 90일 지난 옛 버전 자동 정리
resource "aws_s3_bucket_lifecycle_configuration" "tfstate" {
  bucket = aws_s3_bucket.tfstate.id

  rule {
    id     = "expire-old-state-versions"
    status = "Enabled"

    filter {}

    noncurrent_version_expiration {
      noncurrent_days = 90
    }
  }
}
