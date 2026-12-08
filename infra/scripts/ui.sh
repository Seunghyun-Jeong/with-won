#!/usr/bin/env bash
# 관리 화면 한 번에 열기 — 전부 내 PC 의 localhost 로 연결된다 (외부 공개 없음)
#
#   ./scripts/ui.sh          관리 화면 연결 전부 열기 (백그라운드)
#   ./scripts/ui.sh stop     연결 닫기
#   ./scripts/ui.sh pw       ArgoCD · Grafana · OpenSearch admin 비밀번호 보기 (화면에만, 채팅에 붙이지 말 것)
#
#   ArgoCD    http://localhost:18080   (EKS, kubectl port-forward)
#   Grafana   http://localhost:13000   (EKS, kubectl port-forward)
#   SonarQube http://localhost:19000   (툴 EC2, SSM 포트 포워딩)
#   로그      http://localhost:15601   (로그 EC2 의 OpenSearch Dashboards, SSM 포트 포워딩)
#   알림      http://localhost:19093   (Alertmanager — 지금 울리는 알림·묵음 설정)
#   배포      http://localhost:13100   (Argo Rollouts — 카나리·블루그린 진행, promote/abort)
#   메시      http://localhost:20001/kiali (Kiali — Istio 서비스 그래프·mTLS·트래픽, 읽기 전용)
#   LLM       http://localhost:18000/v1 (로컬 LLM main, OpenAI 호환 — 테스트용)
#
# 포트는 자주 쓰는 8080·3000·9000 과 안 겹치게 1xxxx 로 잡았다.
# 연결이 끊기면 자동으로 다시 붙는다. 단 AWS 세션이 만료되면 → 세션 다시 받고 ./scripts/ui.sh 한 번 더.
# ArgoCD·Grafana·알림만 ❌ 면 대부분 공인 IP 변경 (EKS API 는 admin_cidrs 에서만 접속 가능).
set -euo pipefail
source "$(dirname "$0")/lib.sh"

REGION=$(tfvar region)
STATE_DIR="${XDG_RUNTIME_DIR:-/tmp}/a3-ui"
mkdir -p "$STATE_DIR"

ARGOCD_PORT=18080
GRAFANA_PORT=13000
SONAR_PORT=19000
LOGS_PORT=15601
ALERT_PORT=19093
ROLLOUTS_PORT=13100
KIALI_PORT=20001
LLM_PORT=18000

# start <이름> <명령...>  — 백그라운드로 띄우고 PID 를 기록
# 끊기면 3초 뒤 자동으로 다시 연결한다 (2026-12-01)
#   - SSM 포트 포워딩(SonarQube·OpenSearch)은 20분 쓰지 않으면 세션이 닫힌다
#   - kubectl port-forward 는 파드가 재시작되면 끊긴다
#   → "대시보드 연결이 풀림" 의 대부분이 이것. AWS 세션 자체가 만료되면 재연결도 실패하니 세션 다시 받고 ./scripts/ui.sh
start() {
  local name="$1"; shift
  stop_one "$name"
  nohup setsid bash -c 'while :; do "$@"; echo "[$(date +%T)] 연결 끊김 → 3초 뒤 재연결"; sleep 3; done' _ "$@" \
    >"$STATE_DIR/$name.log" 2>&1 &
  echo $! >"$STATE_DIR/$name.pid"
}

stop_one() {
  local pidfile="$STATE_DIR/$1.pid" pid
  if [ -f "$pidfile" ]; then
    pid=$(cat "$pidfile")
    kill -- "-$pid" 2>/dev/null || kill "$pid" 2>/dev/null || true   # 재연결 루프 + 안의 연결까지 같이
    rm -f "$pidfile"
  fi
}

cmd_open() {
  require_role_credentials

  local cluster
  cluster=$(tf_output 40-eks cluster_name)
  if cluster_exists "$cluster"; then
    aws eks update-kubeconfig --region "$REGION" --name "$cluster" >/dev/null
  fi
  if cluster_exists "$cluster" && ! kubectl version --request-timeout=5s >/dev/null 2>&1; then
    warn "EKS API 에 접속이 안 돼 → 대부분 내 공인 IP 가 바뀐 경우"
    warn "  curl -s https://checkip.amazonaws.com → envs/dev/env.tfvars 의 admin_cidrs 수정 → ./scripts/infra.sh up --yes"
    warn "  (AWS 세션 만료면: aws sts get-caller-identity 로 확인)"
  elif cluster_exists "$cluster"; then
    start argocd  kubectl -n argocd     port-forward svc/argocd-server                 "$ARGOCD_PORT:80"
    start grafana kubectl -n monitoring port-forward svc/kube-prometheus-stack-grafana "$GRAFANA_PORT:80"
    start alertmanager kubectl -n monitoring port-forward svc/kube-prometheus-stack-alertmanager "$ALERT_PORT:9093"
    # 꺼져 있으면(enable_argo_rollouts·enable_kiali=false) 서비스가 없으니 건너뛴다
    stop_one rollouts; stop_one kiali; stop_one llm
    if kubectl -n argo-rollouts get svc argo-rollouts-dashboard >/dev/null 2>&1; then
      start rollouts kubectl -n argo-rollouts port-forward svc/argo-rollouts-dashboard "$ROLLOUTS_PORT:3100"
    fi
    if kubectl -n istio-system get svc kiali >/dev/null 2>&1; then
      start kiali kubectl -n istio-system port-forward svc/kiali "$KIALI_PORT:20001"
    fi
    if kubectl -n agent get svc llm-main >/dev/null 2>&1; then
      start llm kubectl -n agent port-forward svc/llm-main "$LLM_PORT:8000"
    fi
  else
    warn "EKS 클러스터가 없어 → ArgoCD·Grafana 생략 (./scripts/infra.sh up 먼저)"
  fi

  local tools
  tools=$(tf_output 25-tools tools_instance_id)
  if [ -n "$tools" ]; then
    start sonarqube aws ssm start-session --region "$REGION" --target "$tools" \
      --document-name AWS-StartPortForwardingSession \
      --parameters "portNumber=9000,localPortNumber=$SONAR_PORT"
  else
    warn "툴 서버를 못 찾음 → SonarQube 생략"
  fi

  local logs
  logs=$(tf_output 25-tools logs_instance_id)
  if [ -n "$logs" ]; then
    start logs aws ssm start-session --region "$REGION" --target "$logs" \
      --document-name AWS-StartPortForwardingSession \
      --parameters "portNumber=5601,localPortNumber=$LOGS_PORT"
  else
    warn "로그 서버를 못 찾음 → OpenSearch Dashboards 생략"
  fi

  sleep 3
  echo
  log "관리 화면"
  status_line argocd    "$ARGOCD_PORT" "ArgoCD    http://localhost:$ARGOCD_PORT   (admin)"
  status_line grafana   "$GRAFANA_PORT" "Grafana   http://localhost:$GRAFANA_PORT   (admin)  ← 홈 = A3 한눈에 보기"
  status_line sonarqube "$SONAR_PORT" "SonarQube http://localhost:$SONAR_PORT"
  status_line logs      "$LOGS_PORT" "로그      http://localhost:$LOGS_PORT   (admin)  ← Discover → 'A3 에러 로그'"
  status_line alertmanager "$ALERT_PORT" "알림      http://localhost:$ALERT_PORT"
  if [ -f "$STATE_DIR/rollouts.pid" ]; then
    status_line rollouts "$ROLLOUTS_PORT" "배포      http://localhost:$ROLLOUTS_PORT   ← Argo Rollouts (카나리·블루그린)"
  else
    echo "  ⏭  배포(Argo Rollouts) 꺼짐"
  fi
  if [ -f "$STATE_DIR/llm.pid" ]; then
    status_line llm "$LLM_PORT" "LLM       http://localhost:$LLM_PORT/v1   ← 로컬 LLM (모델 로딩 중이면 ❌, 첫 실행 20~40분)"
  else
    echo "  ⏭  로컬 LLM 꺼짐"
  fi
  if [ -f "$STATE_DIR/kiali.pid" ]; then
    status_line kiali "$KIALI_PORT" "메시      http://localhost:$KIALI_PORT/kiali   ← Kiali (Graph 메뉴 → relief-app 선택)"
  else
    echo "  ⏭  메시(Kiali) 꺼짐"
  fi
  echo "  GitLab    $(tf_output 25-tools gitlab_url)"
  echo "  채널계    $(tf_output 45-platform app_url)   ← 피해자 고객 웹"
  echo "  업무계    $(tf_output 45-platform work_url)   ← 직원 심사 웹 (허용 IP 만)"
  echo
  echo "  비밀번호: ./scripts/ui.sh pw   /  닫기: ./scripts/ui.sh stop"
}

# status_line <이름> <포트> <설명> — 프로세스가 살아 있는 것만이 아니라 실제로 포트가 응답하는지까지 확인 (최대 15초)
status_line() {
  local pidfile="$STATE_DIR/$1.pid" port="$2" i
  for i in 1 2 3 4 5; do
    if [ -f "$pidfile" ] && kill -0 "$(cat "$pidfile")" 2>/dev/null \
       && curl -s -o /dev/null --max-time 3 "http://localhost:$port"; then
      echo "  ✅ $3"
      return
    fi
    sleep 3
  done
  echo "  ❌ $3  (로그: $STATE_DIR/$1.log)"
}

cmd_stop() {
  stop_one argocd
  stop_one grafana
  stop_one sonarqube
  stop_one logs
  stop_one alertmanager
  stop_one rollouts
  stop_one kiali
  stop_one llm
  log "연결 닫음"
}

cmd_pw() {
  require_role_credentials
  echo "ArgoCD  admin / $(aws secretsmanager get-secret-value --region "$REGION" --secret-id a3-dev/argocd/admin \
    --query SecretString --output text | sed -E 's/.*"password" *: *"([^"]*)".*/\1/')"
  echo "Grafana admin / $(aws secretsmanager get-secret-value --region "$REGION" --secret-id a3-dev/grafana/admin \
    --query SecretString --output text)"
  echo "OpenSearch admin / $(aws secretsmanager get-secret-value --region "$REGION" --secret-id a3-dev/logs/opensearch-admin \
    --query SecretString --output text)"
  echo "SonarQube admin / (처음 로그인 때 직접 바꾼 비밀번호)"
  echo "Rollouts·Kiali  로그인 없음 (port-forward 로만 접속, Kiali 는 읽기 전용)"
}

case "${1:-open}" in
  open) cmd_open ;;
  stop) cmd_stop ;;
  pw)   cmd_pw ;;
  *)    echo "사용법: $0 [open|stop|pw]"; exit 1 ;;
esac
