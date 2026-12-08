# terraform init -backend-config=backend.hcl 로 각 레이어에 주입된다.
# key(레이어별 state 경로)는 각 레이어 versions.tf 에 있다.
bucket       = "a3-finance-tfstate-541271671655"
region       = "ap-northeast-2"
encrypt      = true
use_lockfile = true
