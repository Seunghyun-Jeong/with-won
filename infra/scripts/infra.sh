#!/usr/bin/env bash
# 사용법:
#   ./scripts/infra.sh up       아침: 전부 켜기 (레이어마다 plan 확인 후 yes)
#   ./scripts/infra.sh up --yes 아침: 확인 없이 한 번에 켜기
#   ./scripts/infra.sh down     저녁: 과금 큰 것만 끄기 (데이터 유지)
#   ./scripts/infra.sh down --keep-db  DB 는 켜둔 채 나머지만 끄기 (팀원 DB 작업용)
#   ./scripts/infra.sh status   지금 과금 중인 리소스 확인
#
# 레이어 성격
#   영구(그대로) : 20-security, 30-data(stop만), 50-cicd
#   토글(power)  : 10-network(NAT), 25-tools(툴·로그 EC2 stop, GitLab ALB 삭제)
#   매일 삭제    : 40-eks, 45-platform
set -euo pipefail
source "$(dirname "$0")/lib.sh"

REGION=""
APPLY=tf_apply   # up --yes 면 tf_apply_auto (확인 없이 진행)
KEEP_DB=0        # down --keep-db 면 1 (RDS stop 생략)

# Helm 차트 로컬 캐시 (GitHub 다운로드 618 오류 대비) → 45-platform charts.tf 가 사용
export A3_CHART_CACHE="${A3_CHART_CACHE:-$HOME/.cache/a3-helm-charts}"
export TF_VAR_chart_cache_dir="$A3_CHART_CACHE"

rds_start() {
  local id status
  id=$(tf_output 30-data db_identifier)
  [ -z "$id" ] && { log "RDS 아직 없음 (첫 실행) → 건너뜀"; return; }
  status=$(aws rds describe-db-instances --region "$REGION" --db-instance-identifier "$id" \
           --query 'DBInstances[0].DBInstanceStatus' --output text 2>/dev/null || echo "missing")
  case "$status" in
    missing)
      log "RDS $id 없음 → 30-data 에서 새로 만든다"; return ;;
    stopped)
      log "RDS start: $id"
      aws rds start-db-instance --region "$REGION" --db-instance-identifier "$id" >/dev/null ;;
    available|starting) ;;
    *)
      warn "RDS 상태 $status → 시작 생략 (30-data apply 결과 확인)"; return ;;
  esac
  log "RDS available 대기 (수 분 걸릴 수 있음)"
  aws rds wait db-instance-available --region "$REGION" --db-instance-identifier "$id"
}

rds_stop() {
  local id status
  id=$(tf_output 30-data db_identifier)
  [ -z "$id" ] && return
  # 백업·변경(Multi-AZ 전환 등) 중이면 stop 이 거부된다 → 끝날 때까지 최대 30분 기다린다
  #   (2026-12-02 실제: 그 시점 상태가 available 이 아니라서 stop 을 건너뛰고 DB 가 켜진 채 남음)
  for _ in $(seq 1 60); do
    status=$(aws rds describe-db-instances --region "$REGION" --db-instance-identifier "$id" \
             --query 'DBInstances[0].DBInstanceStatus' --output text 2>/dev/null || echo "missing")
    case "$status" in
      backing-up|modifying|configuring-*|upgrading|rebooting|starting|maintenance|renaming|storage-optimization)
        log "RDS $status → 끝나면 stop (30초 후 다시 확인)"; sleep 30 ;;
      *) break ;;
    esac
  done
  if [ "$status" = "available" ]; then
    log "RDS stop: $id (7일 지나면 자동으로 다시 켜짐)"
    aws rds stop-db-instance --region "$REGION" --db-instance-identifier "$id" >/dev/null
  else
    log "RDS 상태: $status → stop 생략"
  fi
}

update_kubeconfig() {
  local name
  name=$(tf_output 40-eks cluster_name)
  if [ -n "$name" ]; then
    aws eks update-kubeconfig --region "$REGION" --name "$name" >/dev/null
  fi
}

# 쿠버네티스가 만든 ALB·EBS 가 고아로 남지 않도록 앱부터 지운다
k8s_cleanup() {
  local name
  name=$(tf_output 40-eks cluster_name)
  if ! cluster_exists "$name"; then
    log "클러스터 없음 → 정리 생략"
    return
  fi
  update_kubeconfig

  # EKS API 는 admin_cidrs(내 공인 IP)에서만 열린다. IP 가 바뀌면 여기서 전부 타임아웃 →
  # 앱 ALB·DNS 정리를 못 한 채 destroy 로 넘어가 ALB 가 남는다. 그래서 먼저 확인하고 멈춘다.
  if ! kubectl version --request-timeout=8s >/dev/null 2>&1; then
    die "EKS API 접속 실패 → 공인 IP 가 바뀌었을 가능성이 커.
  1) curl -s https://checkip.amazonaws.com
  2) envs/dev/env.tfvars 의 admin_cidrs 를 그 IP/32 로 수정
  3) ./scripts/infra.sh up --yes   ← tfvars 만 고치면 반영 안 됨. up 이 EKS 허용 IP 를 바꾼다
  4) 다시 down (아직 아무것도 지우지 않았어)"
  fi

  log "ArgoCD Application 삭제 (finalizer 로 앱 리소스까지 같이 삭제)"
  kubectl delete applications.argoproj.io --all -n argocd --wait=true --timeout=5m 2>/dev/null || true

  log "남은 Ingress·PVC 삭제"
  kubectl delete ingress --all -A --wait=true --timeout=5m 2>/dev/null || true
  kubectl delete pvc --all -A --wait=true --timeout=5m 2>/dev/null || true

  log "LB Controller 가 만든 ALB 가 사라질 때까지 대기 (최대 5분)"
  local count
  for _ in $(seq 1 30); do
    count=$(aws resourcegroupstaggingapi get-resources --region "$REGION" \
      --resource-type-filters elasticloadbalancing:loadbalancer \
      --tag-filters "Key=elbv2.k8s.aws/cluster,Values=$name" \
      --query 'length(ResourceTagMappingList)' --output text)
    [ "$count" = "0" ] && { log "앱 ALB 정리 완료"; break; }
    sleep 10
  done
  [ "$count" = "0" ] || warn "앱 ALB 가 아직 남아 있어. down 끝난 뒤 status 로 확인해."

  dns_cleanup_wait
}

# ExternalDNS 는 Ingress 가 사라지면 1분 주기로 앱 DNS 레코드를 지운다.
# 클러스터를 먼저 지우면 레코드가 남으니(없는 ALB 를 가리킴) 지워질 때까지 기다린다.
#   2026-12-06: 서비스 도메인 2개(채널계·업무계) 각각의 존에서 확인
dns_cleanup_wait() {
  local d zone fqdn left pairs=()
  for d in "$(tfvar channel_domain)" "$(tfvar work_domain)"; do
    [ -z "$d" ] && continue
    zone=$(aws route53 list-hosted-zones-by-name --dns-name "$d" \
      --query "HostedZones[?Name=='${d}.'].Id" --output text 2>/dev/null)
    [ -n "$zone" ] && pairs+=("$zone|$d")
  done
  if [ ${#pairs[@]} -eq 0 ]; then
    # 도메인 2개 설정 전 방식 (app.<domain>)
    zone=$(tf_output 20-security public_zone_id)
    fqdn=$(tf_output 45-platform app_url); fqdn="${fqdn#https://}"
    [ -z "$zone" ] || [ -z "$fqdn" ] && return
    pairs=("$zone|$fqdn")
  fi

  local p
  for p in "${pairs[@]}"; do
    zone="${p%%|*}"; fqdn="${p#*|}"
    log "ExternalDNS 가 $fqdn 레코드를 지울 때까지 대기 (최대 3분)"
    left=1
    for _ in $(seq 1 18); do
      left=$(aws route53 list-resource-record-sets --hosted-zone-id "$zone" \
        --query "length(ResourceRecordSets[?Name=='${fqdn}.' && (Type=='A' || Type=='AAAA')])" --output text)
      [ "$left" = "0" ] && { log "$fqdn DNS 레코드 정리 완료"; break; }
      sleep 10
    done
    [ "$left" = "0" ] || dns_force_delete "$zone" "$fqdn"
  done
}

# 남은 앱 A/AAAA 레코드 강제 삭제 (2026-12-06)
#   ExternalDNS 가 소유권 TXT 만 지우고 A/AAAA 를 남기는 경우가 있다.
#   TXT 가 없으면 다음 up 때 ExternalDNS 가 "남의 레코드"로 보고 안 고쳐서 → 죽은 ALB 를 가리킨 채 남음
dns_force_delete() {
  local zone="$1" fqdn="$2" batch
  batch=$(aws route53 list-resource-record-sets --hosted-zone-id "$zone"     --query "ResourceRecordSets[?Name=='${fqdn}.' && (Type=='A' || Type=='AAAA')]" --output json     | jq -c 'if length == 0 then empty else {Changes: map({Action:"DELETE", ResourceRecordSet:.})} end' || true)
  [ -z "$batch" ] && return
  if aws route53 change-resource-record-sets --hosted-zone-id "$zone" --change-batch "$batch" >/dev/null; then
    log "$fqdn 남은 A/AAAA 레코드 삭제 (다음 up 때 ExternalDNS 가 새로 만듦)"
  else
    warn "$fqdn 레코드 삭제 실패 → 콘솔에서 A/AAAA 수동 삭제 필요"
  fi
}

# up 때: 죽은 ALB 를 가리키는 앱 레코드 정리 (2026-12-06)
#   down 중에 정리가 안 됐을 때 대비. 대상 ALB 가 없는 A/AAAA 만 지운다 (살아 있는 레코드는 안 건드림)
#   2026-12-07: set -e 에서 조용히 종료되던 문제 수정
#     - elbv2 조회에 --region 누락 → 기본 리전 없는 셸에서 실패 → 스크립트가 메시지 없이 종료
#     - 마지막 줄 `[ ] && ...` 가 거짓이면 함수가 1 을 돌려줘 set -e 로 종료
#     → 모든 조회에 || true, 조건은 if 로, 함수는 항상 0 으로 끝낸다
dns_stale_cleanup() {
  local d zone target alive
  log "죽은 ALB 를 가리키는 앱 DNS 레코드 확인"
  for d in "$(tfvar channel_domain)" "$(tfvar work_domain)"; do
    [ -z "$d" ] && continue
    zone=$(aws route53 list-hosted-zones-by-name --dns-name "$d" \
      --query "HostedZones[?Name=='${d}.'].Id" --output text 2>/dev/null || true)
    if [ -z "$zone" ] || [ "$zone" = "None" ]; then continue; fi
    target=$(aws route53 list-resource-record-sets --hosted-zone-id "$zone" \
      --query "ResourceRecordSets[?Name=='${d}.' && Type=='A'].AliasTarget.DNSName | [0]" --output text 2>/dev/null || true)
    if [ -z "$target" ] || [ "$target" = "None" ]; then continue; fi
    target="${target%.}"; target="${target#dualstack.}"
    alive=$(aws elbv2 describe-load-balancers --region "$REGION" \
      --query "length(LoadBalancers[?DNSName=='${target}'])" --output text 2>/dev/null || true)
    if [ "$alive" = "0" ]; then
      dns_force_delete "$zone" "$d"
    elif [ -z "$alive" ]; then
      warn "$d 대상 ALB 확인 실패 → DNS 정리 건너뜀 (ExternalDNS 가 못 고치면 콘솔에서 A/AAAA 삭제)"
    fi
  done
  return 0
}

cmd_up() {
  preflight
  require_role_credentials
  REGION=$(tfvar region)

  rds_start                                   # 정지된 RDS 는 수정 불가 → 가장 먼저
  $APPLY 10-network  -var power=true
  $APPLY 20-security
  $APPLY 25-tools    -var power=true
  $APPLY 30-data
  $APPLY 50-cicd                            # ECR 은 클러스터보다 먼저
  $APPLY 40-eks
  update_kubeconfig
  dns_stale_cleanup                           # 죽은 ALB 를 가리키는 앱 DNS 정리 → ExternalDNS 가 새로 만들게
  "$(dirname "$0")/fetch-charts.sh"          # 차트 미리 받기 (재시도) → GitHub 가 막혀도 진행
  $APPLY 45-platform

  "$(dirname "$0")/healthcheck.sh" || warn "healthcheck 에 실패 항목이 있어"
  log "up 완료"
}

cmd_down() {
  preflight
  require_role_credentials
  REGION=$(tfvar region)

  k8s_cleanup
  "$(dirname "$0")/fetch-charts.sh"          # destroy 도 차트를 읽는다 → 캐시로 618 회피
  tf_destroy_auto 45-platform
  tf_destroy_auto 40-eks
  tf_apply_auto   25-tools   -var power=false
  tf_apply_auto   10-network -var power=false
  if [ "$KEEP_DB" = "1" ]; then
    log "--keep-db → RDS 는 켜둔다 (db.t4g.micro 상시 가동 시 월 약 18~20달러)"
  else
    rds_stop
  fi

  "$(dirname "$0")/orphan-check.sh" || true
  log "down 완료"
}

cmd_status() {
  require_role_credentials
  "$(dirname "$0")/orphan-check.sh"
}

case "${1:-}" in
  up)     [ "${2:-}" = "--yes" ] && APPLY=tf_apply_auto; cmd_up ;;
  down)   [ "${2:-}" = "--keep-db" ] && KEEP_DB=1; cmd_down ;;
  status) cmd_status ;;
  *)
    echo "사용법: $0 [up [--yes]|down [--keep-db]|status]"
    exit 1
    ;;
esac
