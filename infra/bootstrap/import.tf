# 이미 있는 state 버킷과 설정을 Terraform 관리로 다시 연결한다 (Terraform 1.5+ import 블록).
# 처음 apply 때 import 되고, 그 뒤로는 이미 관리 중이라 아무 일도 안 한다 (남겨 둬도 안전).
locals {
  existing_bucket = "a3-finance-tfstate-541271671655"
}

import {
  to = aws_s3_bucket.tfstate
  id = local.existing_bucket
}

import {
  to = aws_s3_bucket_versioning.tfstate
  id = local.existing_bucket
}

import {
  to = aws_s3_bucket_server_side_encryption_configuration.tfstate
  id = local.existing_bucket
}

import {
  to = aws_s3_bucket_public_access_block.tfstate
  id = local.existing_bucket
}

import {
  to = aws_s3_bucket_policy.tfstate
  id = local.existing_bucket
}

import {
  to = aws_s3_bucket_lifecycle_configuration.tfstate
  id = local.existing_bucket
}
