#!/usr/bin/env bash
# 지금 과금 중인 리소스를 보여준다. down 이후엔 전부 0 이어야 정상.
set -uo pipefail
source "$(dirname "$0")/lib.sh"

REGION=$(tfvar region)
TEAM_TAG=$(tfvar team | tr '[:lower:]' '[:upper:]')
WARN=0

show() {
  local label="$1" value="$2"
  if [ -z "$value" ] || [ "$value" = "None" ]; then
    echo "  ✅ $label: 없음"
  else
    echo "  ${RED}⚠${RESET}  $label:"
    echo "$value" | sed 's/^/       /'
    WARN=1
  fi
}

echo "[과금 리소스 점검 — Team=$TEAM_TAG, $REGION]"

show "EKS 클러스터" "$(aws eks list-clusters --region "$REGION" --query 'clusters' --output text \
  | tr '\t' '\n' | grep -E "^$(tfvar team)-" || true)"

show "NAT Gateway" "$(aws ec2 describe-nat-gateways --region "$REGION" \
  --filter "Name=tag:Team,Values=$TEAM_TAG" "Name=state,Values=pending,available" \
  --query 'NatGateways[].NatGatewayId' --output text)"

# NAT 용 EIP(a3-dev-nat-*)는 고정 IP 로 일부러 남겨둠 (2026-12-09, 법제처 서버 IP 등록) → 제외
show "놀고 있는 Elastic IP" "$(aws ec2 describe-addresses --region "$REGION" \
  --filters "Name=tag:Team,Values=$TEAM_TAG" \
  --query 'Addresses[?AssociationId==null && !contains(join(``, Tags[?Key==`Name`].Value || `[]`), `-nat-`)].PublicIp' --output text)"

show "로드밸런서 (Terraform)" "$(aws resourcegroupstaggingapi get-resources --region "$REGION" \
  --resource-type-filters elasticloadbalancing:loadbalancer \
  --tag-filters "Key=Team,Values=$TEAM_TAG" \
  --query 'ResourceTagMappingList[].ResourceARN' --output text)"

CLUSTER="$(tfvar team)-$(tfvar env)"
show "로드밸런서 (쿠버네티스 생성)" "$(aws resourcegroupstaggingapi get-resources --region "$REGION" \
  --resource-type-filters elasticloadbalancing:loadbalancer \
  --tag-filters "Key=elbv2.k8s.aws/cluster,Values=$CLUSTER" \
  --query 'ResourceTagMappingList[].ResourceARN' --output text)"

show "실행 중 EC2" "$(aws ec2 describe-instances --region "$REGION" \
  --filters "Name=tag:Team,Values=$TEAM_TAG" "Name=instance-state-name,Values=pending,running" \
  --query 'Reservations[].Instances[].[InstanceId,InstanceType,Tags[?Key==`Name`]|[0].Value]' --output text)"

show "연결 안 된 EBS (PVC 고아 등)" "$(aws ec2 describe-volumes --region "$REGION" \
  --filters "Name=status,Values=available" "Name=tag-key,Values=ebs.csi.aws.com/cluster" \
  --query 'Volumes[].[VolumeId,Size]' --output text)"

DB_STATUS=$(aws rds describe-db-instances --region "$REGION" --db-instance-identifier "$CLUSTER-db" \
  --query 'DBInstances[0].DBInstanceStatus' --output text 2>/dev/null || echo "없음")
echo "  ℹ  RDS $CLUSTER-db: $DB_STATUS"

if [ $WARN -eq 1 ]; then
  echo "${YELLOW}과금 중인 리소스가 있어. up 상태면 정상이고, down 직후라면 확인 필요.${RESET}"
  exit 1
fi
echo "${GREEN}과금 큰 리소스 없음${RESET}"