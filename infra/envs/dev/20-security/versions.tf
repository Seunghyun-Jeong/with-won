terraform {
  required_version = ">= 1.11"

  # provider 버전 고정 (2026-11-26). 올릴 때는 여기 숫자를 바꾸고 레이어별 init -upgrade
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "6.74.0"
    }
    random = {
      source  = "hashicorp/random"
      version = "3.9.1"
    }
  }

  # bucket·region 등은 envs/dev/backend.hcl 에서 주입 (terraform init -backend-config)
  backend "s3" {
    key = "dev/20-security/terraform.tfstate"
  }
}
