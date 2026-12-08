terraform {
  required_version = ">= 1.11"

  # provider 버전 고정 (2026-11-26). 올릴 때는 여기 숫자를 바꾸고 레이어별 init -upgrade
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "6.74.0"
    }
    kubernetes = {
      source  = "hashicorp/kubernetes"
      version = "3.5.0"
    }
    helm = {
      source  = "hashicorp/helm"
      version = "3.3.0"
    }
  }

  backend "s3" {
    key = "dev/45-platform/terraform.tfstate"
  }
}
