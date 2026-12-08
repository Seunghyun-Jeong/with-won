terraform {
  required_version = ">= 1.11"

  # provider 버전 고정 (2026-11-26). 올릴 때는 여기 숫자를 바꾸고 레이어별 init -upgrade
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "6.74.0"
    }
  }
  # 처음엔 버킷이 없어서 로컬 state 였지만, 폴더를 매번 새로 풀면 로컬 state 가 사라지므로
  # 2026-11-26 부터 bootstrap state 도 같은 버킷에 둔다. (import.tf 로 기존 버킷을 다시 연결)
  # backend 블록에는 변수를 못 써서 버킷 이름을 직접 적는다.
  backend "s3" {
    bucket       = "a3-finance-tfstate-541271671655"
    key          = "bootstrap/terraform.tfstate"
    region       = "ap-northeast-2"
    encrypt      = true
    use_lockfile = true
  }
}

provider "aws" {
  region = "ap-northeast-2"

  default_tags {
    tags = {
      Team      = "A3"
      Project   = "finance"
      ManagedBy = "terraform"
    }
  }
}
