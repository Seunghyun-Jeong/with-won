#!/usr/bin/env bash
# 45-platform 이 쓰는 Helm 차트(.tgz)를 미리 받아 둔다 (재시도 포함).
#
#   ./scripts/fetch-charts.sh          # 없는 것만 받기
#   ./scripts/fetch-charts.sh --force  # 다시 받기
#
# - 받을 목록·버전은 45-platform 의 local.helm_charts (= terraform.tfvars chart_versions) 를 그대로 읽는다.
# - 저장 위치: ${A3_CHART_CACHE:-$HOME/.cache/a3-helm-charts} → zip 을 새로 풀어도 유지된다.
# - 한 번 받아 두면 GitHub 다운로드가 막혀도("Error locating chart ... : 618") up / down 이 된다.
# - 못 받은 차트는 경고만 하고 넘어간다 (그 차트는 terraform 이 원래 저장소에서 받으려고 시도).
set -euo pipefail
source "$(dirname "$0")/lib.sh"

CACHE="${A3_CHART_CACHE:-$HOME/.cache/a3-helm-charts}"
FORCE=0; [ "${1:-}" = "--force" ] && FORCE=1
mkdir -p "$CACHE"

command -v helm >/dev/null || { warn "helm 이 없어서 차트 캐시를 건너뜀"; exit 0; }
command -v jq   >/dev/null || { warn "jq 가 없어서 차트 캐시를 건너뜀"; exit 0; }

tf_init 45-platform >/dev/null 2>&1 || { warn "45-platform init 실패 → 차트 캐시 건너뜀"; exit 0; }
dir="$(layer_dir 45-platform)"
list=$(echo 'jsonencode(local.helm_charts)' | terraform -chdir="$dir" console -var-file="$ENV_VARS" 2>/dev/null | jq -r 'fromjson | to_entries[] | select(.value.version != null) | "\(.value.chart) \(.value.version) \(.value.repo)"' | sort -u) \
  || { warn "차트 목록을 못 읽어서 캐시를 건너뜀"; exit 0; }

ok=0; fail=0
while read -r chart ver repo; do
  [ -z "$chart" ] && continue
  file="$CACHE/$chart-$ver.tgz"
  if [ -s "$file" ] && [ "$FORCE" = 0 ]; then ok=$((ok + 1)); continue; fi
  got=0
  for i in 1 2 3 4 5; do
    tmp=$(mktemp -d)
    if helm pull "$chart" --repo "$repo" --version "$ver" -d "$tmp" >/dev/null 2>&1 && [ -s "$tmp/$chart-$ver.tgz" ]; then
      mv "$tmp/$chart-$ver.tgz" "$file"; rm -rf "$tmp"; got=1; break
    fi
    rm -rf "$tmp"
    sleep $((i * 4))
  done
  if [ "$got" = 1 ]; then ok=$((ok + 1)); log "차트 받음: $chart $ver"
  else fail=$((fail + 1)); warn "차트 못 받음 (5회 재시도): $chart $ver ← $repo"; fi
done <<< "$list"

log "Helm 차트 캐시: $ok 개 준비 · $fail 개 실패 ($CACHE)"
