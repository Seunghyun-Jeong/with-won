#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# Bedrock 호출 확인 — 보안 에이전트와 같은 SA(secops/sbom-agent, Pod Identity)로 임시 파드를 띄워
#   1) ConfigMap a3-llm-config 의 모델(main/sub)이 응답하는지
#   2) 허용 안 한 모델(nova-micro)은 AccessDenied 인지  → IAM 최소 권한 확인
# 사용: ./scripts/bedrock-check.sh
# ---------------------------------------------------------------------------
set -uo pipefail
source "$(dirname "$0")/lib.sh"

NS=secops
SA=sbom-agent
IMAGE="amazon/aws-cli:2.27.0"     # latest 금지
DENY_MODEL="apac.amazon.nova-micro-v1:0"
REGION=$(kubectl -n "$NS" get cm a3-llm-config -o jsonpath='{.data.BEDROCK_REGION}' 2>/dev/null)

if [ -z "$REGION" ]; then
  echo "❌ secops/a3-llm-config 없음 → 40-eks bedrock_models 설정 후 40-eks, 45-platform apply"
  exit 1
fi

MODELS=$(kubectl -n "$NS" get cm a3-llm-config -o json \
  | python3 -c 'import json,sys; d=json.load(sys.stdin)["data"]; print(" ".join(v for k,v in sorted(d.items()) if k.startswith("LLM_") and k.endswith("_MODEL")))')

run_pod() { # $1=이름 $2=모델 → 응답 텍스트 또는 에러
  local name=$1 model=$2
  kubectl -n "$NS" delete pod "$name" --ignore-not-found >/dev/null 2>&1
  kubectl -n "$NS" run "$name" --image="$IMAGE" --restart=Never --quiet \
    --overrides="$(cat <<JSON
{
  "spec": {
    "serviceAccountName": "$SA",
    "securityContext": { "runAsNonRoot": true, "runAsUser": 1000, "seccompProfile": { "type": "RuntimeDefault" } },
    "containers": [{
      "name": "$name",
      "image": "$IMAGE",
      "env": [{ "name": "HOME", "value": "/tmp" }],
      "args": ["bedrock-runtime", "converse", "--region", "$REGION", "--model-id", "$model",
               "--messages", "[{\"role\":\"user\",\"content\":[{\"text\":\"Reply with exactly: OK\"}]}]",
               "--inference-config", "{\"maxTokens\":10}",
               "--query", "output.message.content[0].text", "--output", "text"],
      "securityContext": { "allowPrivilegeEscalation": false, "capabilities": { "drop": ["ALL"] } },
      "resources": { "requests": { "cpu": "50m", "memory": "128Mi" }, "limits": { "memory": "256Mi" } }
    }]
  }
}
JSON
)" >/dev/null
  kubectl -n "$NS" wait pod "$name" --for=jsonpath='{.status.phase}'=Succeeded --timeout=90s >/dev/null 2>&1 \
    || kubectl -n "$NS" wait pod "$name" --for=jsonpath='{.status.phase}'=Failed --timeout=5s >/dev/null 2>&1
  kubectl -n "$NS" logs "$name" 2>&1 | tail -3
  kubectl -n "$NS" delete pod "$name" --ignore-not-found >/dev/null 2>&1
}

echo "[Bedrock 엔드포인트 DNS]"
ep=$(aws ec2 describe-vpc-endpoints --region "$REGION" \
  --filters "Name=service-name,Values=com.amazonaws.${REGION}.bedrock-runtime" "Name=tag:Team,Values=A3" \
  --query 'VpcEndpoints[0].State' --output text 2>/dev/null)
if [ "$ep" = "available" ]; then echo "  ✅ VPC 엔드포인트 available (NAT 안 거침)"; else echo "  ⚠️  VPC 엔드포인트: ${ep:-없음} (NAT 경유로 호출됨)"; fi

FAIL=0
echo "[허용 모델 호출]"
i=0
for m in $MODELS; do
  i=$((i+1))
  out=$(run_pod "bedrock-check-$i" "$m")
  if echo "$out" | grep -qi "OK"; then echo "  ✅ $m → $out"; else echo "  ❌ $m → $out"; FAIL=1; fi
done

echo "[허용 안 한 모델은 막히는지]"
out=$(run_pod bedrock-check-deny "$DENY_MODEL")
if echo "$out" | grep -q "AccessDenied"; then echo "  ✅ $DENY_MODEL → AccessDenied (최소 권한 OK)"; else echo "  ❌ $DENY_MODEL → $out"; FAIL=1; fi

exit $FAIL
