#!/usr/bin/env bash
# 공통 함수. infra.sh / healthcheck.sh / orphan-check.sh 가 source 한다.

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_NAME="${ENV_NAME:-dev}"
ENV_DIR="$ROOT/envs/$ENV_NAME"
ENV_VARS="$ENV_DIR/env.tfvars"
BACKEND_HCL="$ENV_DIR/backend.hcl"

RED=$'\033[31m'; GREEN=$'\033[32m'; YELLOW=$'\033[33m'; RESET=$'\033[0m'

log()  { echo "${GREEN}==>${RESET} $*"; }
warn() { echo "${YELLOW}[경고]${RESET} $*"; }
die()  { echo "${RED}[중단]${RESET} $*" >&2; exit 1; }

# env.tfvars 에서 문자열 값 하나 읽기 (예: tfvar region)
tfvar() {
  grep -E "^[[:space:]]*$1[[:space:]]*=" "$ENV_VARS" | head -n1 | sed -E 's/^[^=]*=[[:space:]]*"?([^"]*)"?.*/\1/'
}

# TODO 가 남아 있는 설정 파일이 있으면 멈춘다
preflight() {
  local hits
  hits=$(grep -rln --include='*.tfvars' --include='backend.hcl' 'TODO' "$ENV_DIR" || true)
  if [ -n "$hits" ]; then
    echo "$hits"
    die "위 파일에 TODO 가 남아 있어. 값을 채운 뒤 다시 실행해."
  fi
  command -v terraform >/dev/null || die "terraform 이 없어"
  command -v aws >/dev/null || die "aws CLI 가 없어"
  command -v kubectl >/dev/null || warn "kubectl 이 없어 (healthcheck·down 정리 단계에 필요)"
  clean_zone_identifier
  sync_common
  check_admin_ip
}

# Windows 탐색기로 zip 을 풀면 파일마다 "<파일>:Zone.Identifier" 가 생긴다 (다운로드 표시).
# helm 로컬 차트가 이걸 YAML 로 읽다가 실패하므로 실행 전에 지운다.
clean_zone_identifier() {
  local n
  n=$(find "$ROOT" -name '*:Zone.Identifier' 2>/dev/null | wc -l)
  if [ "$n" -gt 0 ]; then
    find "$ROOT" -name '*:Zone.Identifier' -delete
    warn "Windows 다운로드 표시 파일(Zone.Identifier) ${n}개 삭제"
  fi
  return 0
}

# envs/dev/_shared/common.tf (원본) → 각 레이어 common.tf 로 복사
# Terraform 은 다른 폴더의 .tf 를 include 할 수 없어서 레이어마다 사본이 필요하다.
# 사본을 직접 고치면 다음 실행 때 원본으로 덮어써지므로 수정은 항상 원본에서.
sync_common() {
  local src="$ENV_DIR/_shared/common.tf" dst changed=0
  [ -f "$src" ] || die "$src 가 없어"
  for dst in "$ENV_DIR"/[0-9]*/common.tf; do
    if ! cmp -s "$src" "$dst"; then
      cp "$src" "$dst"
      changed=1
      warn "$(basename "$(dirname "$dst")")/common.tf 가 원본과 달라서 원본으로 덮어씀"
    fi
  done
  [ "$changed" = 0 ] && log "common.tf 7개 레이어 원본과 동일"
  return 0
}

# 지금 내 공인 IP 가 env.tfvars 의 admin_cidrs 에 들어 있는지 확인 (EKS API 는 그 IP 에서만 열린다)
# 와이파이·장소가 바뀌면 IP 가 바뀌어 45-platform 단계에서 i/o timeout 으로 실패하기 때문에 미리 멈춘다
check_admin_ip() {
  local ip
  ip=$(curl -s --max-time 5 https://checkip.amazonaws.com | tr -d '[:space:]')
  [ -z "$ip" ] && { warn "공인 IP 확인 실패 → admin_cidrs 점검 생략"; return; }
  if ! grep -E '^[[:space:]]*admin_cidrs' "$ENV_VARS" | grep -q "\"$ip/32\""; then
    die "지금 공인 IP $ip 가 envs/dev/env.tfvars 의 admin_cidrs 에 없어.
  admin_cidrs = [\"$ip/32\"]   (여러 장소면 [\"IP1/32\", \"IP2/32\"])
  로 고친 뒤 다시 실행해. 고치기만 하면 되고, up 이 EKS 에 반영한다."
  fi
}

# 역할(assumed-role) 자격증명인지 확인
require_role_credentials() {
  if ! aws sts get-caller-identity --query Arn --output text 2>/dev/null | grep -q assumed-role; then
    echo "역할 자격증명이 없어. 먼저 실행해:"
    echo '  eval "$(aws configure export-credentials --profile A3_user01 --format env)"'
    exit 1
  fi
}

layer_dir() { echo "$ENV_DIR/$1"; }

tf_init() {
  terraform -chdir="$(layer_dir "$1")" init -input=false -upgrade=false \
    -backend-config="$BACKEND_HCL" >/dev/null
}

# tf_apply <layer> [추가 인자...]  — 사람이 plan 을 보고 yes 를 입력한다
tf_apply() {
  local layer="$1"; shift
  log "[$layer] apply $*"
  tf_init "$layer"
  terraform -chdir="$(layer_dir "$layer")" apply -var-file="$ENV_VARS" "$@"
}

# tf_apply_auto <layer> [추가 인자...]  — down 처럼 정해진 동작은 자동 승인
tf_apply_auto() {
  local layer="$1"; shift
  log "[$layer] apply (auto) $*"
  tf_init "$layer"
  terraform -chdir="$(layer_dir "$layer")" apply -input=false -auto-approve -var-file="$ENV_VARS" "$@"
}

tf_destroy_auto() {
  local layer="$1"; shift
  log "[$layer] destroy (auto)"
  tf_init "$layer"
  terraform -chdir="$(layer_dir "$layer")" destroy -input=false -auto-approve -var-file="$ENV_VARS" "$@"
}

# tf_output <layer> <name>  — state 가 없거나 output 이 없으면 빈 문자열
tf_output() {
  tf_init "$1" 2>/dev/null || return 0
  terraform -chdir="$(layer_dir "$1")" output -raw "$2" 2>/dev/null || true
}

cluster_exists() {
  local name="$1"
  [ -n "$name" ] && aws eks describe-cluster --name "$name" --region "$(tfvar region)" >/dev/null 2>&1
}
