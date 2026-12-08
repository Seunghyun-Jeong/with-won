variable "repositories" {
  description = "ECR 리포지토리 이름 (앞에 a3-dev- 가 붙는다)"
  type        = list(string)
  default     = ["relief-backend", "relief-customer", "relief-employee"]
}

variable "keep_image_count" {
  description = "리포지토리마다 보관할 최근 이미지 수"
  type        = number
  default     = 30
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
  sec = data.terraform_remote_state.security.outputs
}

resource "aws_ecr_repository" "this" {
  for_each = toset(var.repositories)

  name = "${local.prefix}-${each.key}"

  # 같은 태그 덮어쓰기 금지 → "이 태그 = 이 커밋" 이 항상 보장된다
  image_tag_mutability = "IMMUTABLE"

  # dev 라 이미지가 남아 있어도 지울 수 있게
  force_delete = true

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "KMS"
    kms_key         = local.sec.kms_key_arn
  }
}

resource "aws_ecr_lifecycle_policy" "this" {
  for_each = aws_ecr_repository.this

  repository = each.value.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "keep last ${var.keep_image_count} images"
      selection = {
        tagStatus   = "any"
        countType   = "imageCountMoreThan"
        countNumber = var.keep_image_count
      }
      action = { type = "expire" }
    }]
  })
}
