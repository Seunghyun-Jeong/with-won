# ===========================================================================
# 영구 저장소 (S3) — 클러스터를 매일 지워도 남는 것 (2026-11-30 추가)
#   llm-models : 로컬 LLM 가중치 (Hugging Face 에서 한 번만 받아 보관 → 매일 여기서 빠르게 로드)
#   sbom       : 우리 자산 목록(SBOM). CI 가 이미지 빌드마다 CycloneDX 를 올리고, SBOM 에이전트가 읽는다
#                자산 목록은 공격자에게 지도이므로 KMS 암호화 + A3 역할만 접근
# 버킷 이름은 규칙으로 정한다 → 앞 레이어(25-tools)도 이름으로 권한을 걸 수 있게
# ===========================================================================
locals {
  llm_models_bucket = "${local.prefix}-llm-models-${data.aws_caller_identity.current.account_id}"
  sbom_bucket       = "${local.prefix}-sbom-${data.aws_caller_identity.current.account_id}"

  # 2026-12-06 WITH WON 서류 버킷 2개 (둘 다 개인정보 형태라 KMS + 버전 관리 + TLS 강제)
  #   evidence : 앱이 실제로 받은 증빙 원본 (백엔드만 읽기·쓰기). 클러스터를 지워도 남는다
  #   samples  : 시연용 사건 서류·과거 사건 원본 보관함 (사람이 올리고, 백엔드는 읽기만)
  doc_buckets = {
    evidence = "${local.prefix}-relief-evidence-${data.aws_caller_identity.current.account_id}"
    samples  = "${local.prefix}-relief-samples-${data.aws_caller_identity.current.account_id}"
  }
}

# --- LLM 모델 가중치 (공개 모델이라 SSE-S3) -----------------------------------
resource "aws_s3_bucket" "llm_models" {
  bucket = local.llm_models_bucket
}

resource "aws_s3_bucket_public_access_block" "llm_models" {
  bucket                  = aws_s3_bucket.llm_models.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "llm_models" {
  bucket = aws_s3_bucket.llm_models.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_policy" "llm_models" {
  bucket = aws_s3_bucket.llm_models.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid       = "DenyInsecureTransport"
      Effect    = "Deny"
      Principal = "*"
      Action    = "s3:*"
      Resource  = [aws_s3_bucket.llm_models.arn, "${aws_s3_bucket.llm_models.arn}/*"]
      Condition = { Bool = { "aws:SecureTransport" = "false" } }
    }]
  })
}

# --- SBOM (자산 목록, KMS 암호화 + 버전 관리) ----------------------------------
resource "aws_s3_bucket" "sbom" {
  bucket = local.sbom_bucket
}

resource "aws_s3_bucket_public_access_block" "sbom" {
  bucket                  = aws_s3_bucket.sbom.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_versioning" "sbom" {
  bucket = aws_s3_bucket.sbom.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "sbom" {
  bucket = aws_s3_bucket.sbom.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = "aws:kms"
      kms_master_key_id = local.sec.kms_key_arn
    }
    bucket_key_enabled = true
  }
}

# 이전 버전(덮어써진 latest 등)은 90일 뒤 삭제
resource "aws_s3_bucket_lifecycle_configuration" "sbom" {
  bucket = aws_s3_bucket.sbom.id
  rule {
    id     = "expire-old-versions"
    status = "Enabled"
    filter {}
    noncurrent_version_expiration {
      noncurrent_days = 90
    }
  }
}

resource "aws_s3_bucket_policy" "sbom" {
  bucket = aws_s3_bucket.sbom.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid       = "DenyInsecureTransport"
      Effect    = "Deny"
      Principal = "*"
      Action    = "s3:*"
      Resource  = [aws_s3_bucket.sbom.arn, "${aws_s3_bucket.sbom.arn}/*"]
      Condition = { Bool = { "aws:SecureTransport" = "false" } }
    }]
  })
}

# --- WITH WON 서류 버킷 (증빙 · 샘플, 2026-12-06) -------------------------------
#   버킷 이름은 위 locals.doc_buckets. 접근 권한은 40-eks 의 backend Pod Identity
resource "aws_s3_bucket" "docs" {
  for_each = local.doc_buckets
  bucket   = each.value
}

resource "aws_s3_bucket_public_access_block" "docs" {
  for_each                = aws_s3_bucket.docs
  bucket                  = each.value.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_ownership_controls" "docs" {
  for_each = aws_s3_bucket.docs
  bucket   = each.value.id
  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_versioning" "docs" {
  for_each = aws_s3_bucket.docs
  bucket   = each.value.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "docs" {
  for_each = aws_s3_bucket.docs
  bucket   = each.value.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = "aws:kms"
      kms_master_key_id = local.sec.kms_key_arn
    }
    bucket_key_enabled = true
  }
}

# 덮어써지거나 지워진 이전 버전은 30일 뒤 삭제 (실수로 지운 파일은 30일 안에 되살릴 수 있다)
resource "aws_s3_bucket_lifecycle_configuration" "docs" {
  for_each = aws_s3_bucket.docs
  bucket   = each.value.id
  rule {
    id     = "expire-old-versions"
    status = "Enabled"
    filter {}
    noncurrent_version_expiration {
      noncurrent_days = 30
    }
    abort_incomplete_multipart_upload {
      days_after_initiation = 1
    }
  }
}

resource "aws_s3_bucket_policy" "docs" {
  for_each = aws_s3_bucket.docs
  bucket   = each.value.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid       = "DenyInsecureTransport"
      Effect    = "Deny"
      Principal = "*"
      Action    = "s3:*"
      Resource  = [each.value.arn, "${each.value.arn}/*"]
      Condition = { Bool = { "aws:SecureTransport" = "false" } }
    }]
  })

  depends_on = [aws_s3_bucket_public_access_block.docs]
}
