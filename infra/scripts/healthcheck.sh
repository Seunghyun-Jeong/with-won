#!/usr/bin/env bash
# up 이후 전체가 정상인지 ✅/❌ 로 확인한다.
set -uo pipefail
source "$(dirname "$0")/lib.sh"

FAIL=0
ok()   { echo "  ✅ $*"; }
bad()  { echo "  ❌ $*"; FAIL=1; }

REGION=$(tfvar region)

echo "[EKS]"
CLUSTER=$(tf_output 40-eks cluster_name)
if cluster_exists "$CLUSTER"; then
  ok "클러스터 $CLUSTER ACTIVE"
  aws eks update-kubeconfig --region "$REGION" --name "$CLUSTER" >/dev/null

  total=$(kubectl get nodes --no-headers 2>/dev/null | wc -l)
  ready=$(kubectl get nodes --no-headers 2>/dev/null | awk '$2=="Ready"' | wc -l)
  if [ "$total" -gt 0 ] && [ "$total" -eq "$ready" ]; then ok "노드 $ready/$total Ready"; else bad "노드 $ready/$total Ready"; fi

  notrun=$(kubectl get pods -A --no-headers 2>/dev/null | awk '$4!="Running" && $4!="Completed"' | wc -l)
  if [ "$notrun" -eq 0 ]; then ok "모든 파드 Running"; else bad "Running 이 아닌 파드 $notrun 개 (kubectl get pods -A 확인)"; fi

  # Ingress(ALB) 가 만들어지는 동안은 Progressing → 최대 5분 Healthy 대기
  for _ in $(seq 1 20); do
    kubectl get applications.argoproj.io -n argocd -o jsonpath='{.items[*].status.health.status}' 2>/dev/null \
      | grep -qE 'Progressing|Missing' || break
    sleep 15
  done
  apps=$(kubectl get applications.argoproj.io -n argocd \
         -o jsonpath='{range .items[*]}{.metadata.name}={.status.sync.status}/{.status.health.status}{"\n"}{end}' 2>/dev/null || true)
  if [ -z "$apps" ]; then
    echo "  ⏭  ArgoCD Application 없음 (enable_argocd_apps=false)"
  else
    while IFS= read -r line; do
      case "$line" in
        *=Synced/Healthy) ok "ArgoCD $line" ;;
        *) bad "ArgoCD $line" ;;
      esac
    done <<< "$apps"
  fi

  echo "[오토스케일 · 로그 · 알림]"
  if kubectl top nodes >/dev/null 2>&1; then ok "metrics-server (kubectl top 동작)"; else bad "metrics-server 응답 없음 → HPA 동작 안 함"; fi
  hpa=$(kubectl get hpa -A --no-headers 2>/dev/null | wc -l)
  if [ "$hpa" -gt 0 ]; then ok "HPA ${hpa}개"; else echo "  ⏭  HPA 없음 (manifest-repo 에 hpa.yaml 올리기 전)"; fi
  ready_deploy() {  # <ns> <deploy> <이름>
    local r; r=$(kubectl -n "$1" get deploy "$2" -o jsonpath='{.status.readyReplicas}' 2>/dev/null)
    if [ "${r:-0}" -ge 1 ]; then ok "$3"; else bad "$3 안 뜸 (kubectl -n $1 get pods)"; fi
  }
  ready_deploy kube-system cluster-autoscaler "Cluster Autoscaler"
  fb_want=$(kubectl -n monitoring get ds fluent-bit -o jsonpath='{.status.desiredNumberScheduled}' 2>/dev/null)
  fb_ready=$(kubectl -n monitoring get ds fluent-bit -o jsonpath='{.status.numberReady}' 2>/dev/null)
  if [ -n "$fb_want" ] && [ "$fb_want" = "$fb_ready" ]; then ok "Fluent Bit ${fb_ready}/${fb_want} 노드"; else bad "Fluent Bit ${fb_ready:-0}/${fb_want:-?} 노드"; fi
  am=$(kubectl -n monitoring get pods -l app.kubernetes.io/name=alertmanager --no-headers 2>/dev/null | awk '$3=="Running"' | wc -l)
  if [ "$am" -ge 1 ]; then ok "Alertmanager"; else bad "Alertmanager 안 뜸"; fi

  echo "[서비스 메시 · 점진 배포]"
  ready_ds() {  # <ns> <ds> <이름>
    local want rdy
    want=$(kubectl -n "$1" get ds "$2" -o jsonpath='{.status.desiredNumberScheduled}' 2>/dev/null)
    rdy=$(kubectl -n "$1" get ds "$2" -o jsonpath='{.status.numberReady}' 2>/dev/null)
    if [ -n "$want" ] && [ "$want" = "$rdy" ]; then ok "$3 ${rdy}/${want} 노드"; else bad "$3 ${rdy:-0}/${want:-?} 노드"; fi
  }
  if kubectl get ns istio-system >/dev/null 2>&1; then
    ready_deploy istio-system istiod "istiod (메시 컨트롤 플레인)"
    ready_ds istio-system istio-cni-node "istio-cni"
    ready_ds istio-system ztunnel "ztunnel (mTLS)"
    ready_deploy relief-app relief-gateway-istio "입구 게이트웨이 (ALB 뒤)"
    # agent waypoint 는 로컬 LLM 을 켤 때만 뜬다 (2026-12-06)
    if kubectl -n agent get gateway waypoint >/dev/null 2>&1; then
      ready_deploy agent waypoint "agent waypoint (L7, 로컬 LLM)"
    fi
    for ns in relief-app agent; do
      if [ "$(kubectl get ns "$ns" -o jsonpath='{.metadata.labels.istio\.io/dataplane-mode}' 2>/dev/null)" = "ambient" ]; then
        ok "$ns 메시 편입 (ambient)"
      else
        bad "$ns 메시 라벨 없음"
      fi
    done
    if kubectl -n istio-system get deploy kiali >/dev/null 2>&1; then ready_deploy istio-system kiali "Kiali"; fi
  else
    echo "  ⏭  Istio 꺼짐 (enable_istio)"
  fi
  echo "[로컬 LLM]"
  gpu_nodes=$(kubectl get nodes -l a3/role=llm --no-headers 2>/dev/null | grep -c " Ready" || true)
  if [ "$gpu_nodes" -gt 0 ]; then
    ok "GPU 노드 ${gpu_nodes}대 Ready"
    gpus=$(kubectl get nodes -l a3/role=llm -o jsonpath='{range .items[*]}{.status.allocatable.nvidia\.com/gpu}{" "}{end}' 2>/dev/null)
    if echo "$gpus" | grep -q "[1-9]"; then ok "GPU 인식 (nvidia.com/gpu: ${gpus})"; else bad "GPU 미인식 → kubectl -n kube-system get ds nvidia-device-plugin"; fi
    for d in $(kubectl -n agent get deploy -l app=a3-llm -o jsonpath='{.items[*].metadata.name}' 2>/dev/null); do
      r=$(kubectl -n agent get deploy "$d" -o jsonpath='{.status.readyReplicas}' 2>/dev/null)
      if [ "${r:-0}" -ge 1 ]; then
        ok "$d 준비됨"
      else
        echo "  ⏳ $d 준비 중 (첫 실행은 모델 다운로드 20~40분: kubectl -n agent logs deploy/$d -c fetch-model -f)"
      fi
    done
  else
    echo "  ⏭  GPU 노드 없음 (40-eks enable_gpu_node)"
  fi
  echo "[보안 에이전트 · Bedrock]"
  if kubectl -n secops get cm a3-llm-config >/dev/null 2>&1; then
    models=$(kubectl -n secops get cm a3-llm-config -o jsonpath='{.data.LLM_MAIN_MODEL} / {.data.LLM_SUB_MODEL}')
    ok "a3-llm-config 있음 (${models})"
    echo "  ℹ️  실제 호출 확인: ./scripts/bedrock-check.sh"
  else
    echo "  ⏭  Bedrock 설정 없음 (40-eks bedrock_models)"
  fi
  if kubectl -n secops get deploy sbom-agent >/dev/null 2>&1; then
    ready_deploy secops sbom-agent "보안 에이전트"
    last=$(kubectl -n secops logs deploy/sbom-agent --tail=200 2>/dev/null | grep -E "검사:|변화:" | tail -1)
    [ -n "$last" ] && echo "  ℹ️  ${last#* INFO * }"
  else
    echo "  ⏭  보안 에이전트 없음 (manifest-repo apps/secops · 45-platform enable_secops_agent)"
  fi
  if kubectl get ns argo-rollouts >/dev/null 2>&1; then
    ready_deploy argo-rollouts argo-rollouts "Argo Rollouts 컨트롤러"
    ro=$(kubectl get rollouts.argoproj.io -A --no-headers 2>/dev/null | wc -l)
    if [ "$ro" -gt 0 ]; then
      ok "Rollout ${ro}개"
      while read -r n p; do
        case "$p" in
          Healthy)             ok "  $n $p" ;;
          Progressing|Paused)  echo "  ⏳ $n $p (배포 진행 중)" ;;
          *)                   bad "  $n ${p:-?} (kubectl argo rollouts get rollout ...)" ;;
        esac
      done < <(kubectl get rollouts.argoproj.io -A -o jsonpath='{range .items[*]}{.metadata.namespace}/{.metadata.name} {.status.phase}{"\n"}{end}' 2>/dev/null)
    else
      echo "  ⏭  Rollout 없음 (manifest-repo 에 rollout-*.yaml 올리기 전)"
    fi
  else
    echo "  ⏭  Argo Rollouts 꺼짐 (enable_argo_rollouts)"
  fi
else
  bad "EKS 클러스터 없음"
fi

echo "[로그 서버]"
LOGS_ID=$(tf_output 25-tools logs_instance_id)
if [ -n "$LOGS_ID" ]; then
  st=$(aws ec2 describe-instances --region "$REGION" --instance-ids "$LOGS_ID" \
       --query 'Reservations[0].Instances[0].State.Name' --output text 2>/dev/null)
  [ "$st" = "running" ] && ok "로그 EC2 running" || bad "로그 EC2 상태 $st"

  # 컨테이너·화면까지 확인 (SSM 명령, 20초 정도) — 2026-12-01
  if [ "$st" = "running" ]; then
    cid=$(aws ssm send-command --region "$REGION" --instance-ids "$LOGS_ID" --document-name AWS-RunShellScript \
          --comment "a3 healthcheck logs" \
          --parameters 'commands=["docker ps --format \"{{.Names}}={{.Status}}\" | sort","curl -s -o /dev/null -w \"dashboards=%{http_code}\" http://127.0.0.1:5601/api/status; echo","df -h /data | tail -1 | awk \"{print \\\"disk=\\\" \\$5}\""]' \
          --query Command.CommandId --output text 2>/dev/null || true)
    out=""
    if [ -n "$cid" ]; then
      for _ in 1 2 3 4 5 6 7 8; do
        sleep 3
        out=$(aws ssm get-command-invocation --region "$REGION" --command-id "$cid" --instance-id "$LOGS_ID" \
              --query StandardOutputContent --output text 2>/dev/null || true)
        [ -n "$out" ] && break
      done
    fi
    if [ -z "$out" ]; then
      bad "로그 EC2 내부 확인 실패 (SSM 에이전트 준비 중일 수 있음 → 1~2분 뒤 다시)"
    else
      echo "$out" | grep -q '^opensearch=Up'            && ok "OpenSearch 컨테이너 Up"            || bad "OpenSearch 컨테이너 안 떠 있음 → SSM 접속 후: cd /opt/logs && sudo docker compose --env-file .env up -d"
      echo "$out" | grep -q '^opensearch-dashboards=Up' && ok "Dashboards 컨테이너 Up"            || bad "Dashboards 컨테이너 안 떠 있음 → SSM 접속 후: sudo /opt/logs/bootstrap.sh"
      echo "$out" | grep -qE '^dashboards=(200|401)'     && ok "Dashboards 응답 ($(echo "$out" | grep -o '^dashboards=[0-9]*'))" \
                                                          || bad "Dashboards 응답 없음 ($(echo "$out" | grep -o '^dashboards=[0-9]*')) → 막 켜졌으면 1~2분 기다리기"
      echo "  ℹ️  로그 디스크 사용량 $(echo "$out" | grep -o 'disk=.*' | cut -d= -f2)"
    fi
  fi
fi

# Fluent Bit → OpenSearch 전송 오류 (최근 10분)
if kubectl -n monitoring get ds fluent-bit >/dev/null 2>&1; then
  fb_err=$(kubectl -n monitoring logs ds/fluent-bit --since=10m --all-containers 2>/dev/null \
           | grep -cE "\[error\]|failed to flush|connection (refused|timed out)|no upstream connections" || true)
  if [ "${fb_err:-0}" = "0" ]; then ok "Fluent Bit → OpenSearch 전송 오류 없음 (10분)"
  else bad "Fluent Bit 전송 오류 ${fb_err}건 (10분) → kubectl -n monitoring logs ds/fluent-bit --since=10m | grep -iE 'error|flush'"; fi
fi

echo "[RDS]"
DB=$(tf_output 30-data db_identifier)
if [ -n "$DB" ]; then
  st=$(aws rds describe-db-instances --region "$REGION" --db-instance-identifier "$DB" \
       --query 'DBInstances[0].DBInstanceStatus' --output text 2>/dev/null)
  [ "$st" = "available" ] && ok "RDS available" || bad "RDS 상태 $st"
fi

echo "[URL]"
check_url() {
  local url="$1" code
  [ -z "$url" ] && return
  code=$(curl -s -o /dev/null -w '%{http_code}' -m 15 "$url" || echo 000)
  if [[ "$code" =~ ^(2|3) ]]; then ok "$url → $code"; else bad "$url → $code"; fi
}
# 앱은 up 직후 ALB 생성·DNS 연결에 수 분 걸린다 → 준비될 때까지 기다렸다가 판정
wait_url() {
  local url="$1" tries="$2" code
  for _ in $(seq 1 "$tries"); do
    code=$(curl -s -o /dev/null -w '%{http_code}' -m 10 "$url" || echo 000)
    [[ "$code" =~ ^(2|3) ]] && return 0
    sleep 15
  done
  return 1
}
check_url "$(tf_output 25-tools gitlab_url)/users/sign_in"
APP_URL=$(tf_output 45-platform app_url)
WORK_URL=$(tf_output 45-platform work_url)
if kubectl get ingress -A --no-headers 2>/dev/null | grep -q .; then
  echo "  …  앱 ALB·DNS 준비 대기 (최대 6분)"
  wait_url "$APP_URL" 24 || true
  check_url "$APP_URL"
  # 업무계는 허용 IP 만 통과 → 이 PC 가 employee_allowed_cidrs 안에 있어야 성공
  if [[ "$WORK_URL" == https://* ]]; then
    wait_url "$WORK_URL" 12 || true
    check_url "$WORK_URL"
  fi
else
  echo "  ⏭  앱 Ingress 없음 → $APP_URL 확인 생략"
fi

exit $FAIL
