#!/usr/bin/env bash
# 떠 있는 GitLab 서버의 주소(external_url)를 env.tfvars 의 gitlab.<domain> 으로 맞춘다. (2026-12-06)
#   왜 따로 하나: 툴 EC2 는 첫 부팅 설정(user_data)을 다시 돌리지 않는다 (데이터 보호, ignore_changes)
#   → Terraform 이 DNS·인증서·ALB 는 바꿔도, GitLab 안에 적힌 자기 주소는 그대로 남는다
#   하는 일: 서버의 /opt/tools/docker-compose.yml 의 external_url 한 줄을 바꾸고 GitLab 컨테이너만 다시 만든다
#           저장소·계정·Runner 데이터(/data/gitlab)는 그대로. GitLab 이 다시 뜨는 3~5분 동안 접속 안 됨
#   Runner·ArgoCD 는 내부 주소(gitlab.a3.internal)를 써서 영향 없음
#
#   ./scripts/gitlab-url.sh           # 바꾸기
#   ./scripts/gitlab-url.sh --check   # 지금 서버에 적힌 주소만 보기
set -euo pipefail
source "$(dirname "$0")/lib.sh"

REGION=$(tfvar region)
NEW_URL="https://gitlab.$(tfvar domain)"
ID=$(tf_output 25-tools tools_instance_id)
[ -n "$ID" ] || die "툴 EC2 를 못 찾음 → ./scripts/infra.sh up 먼저"

run() {  # run <설명> <셸 명령> — SSM 으로 툴 EC2 에서 실행하고 출력 반환
  local cid out st
  cid=$(aws ssm send-command --region "$REGION" --instance-ids "$ID" --document-name AWS-RunShellScript \
        --comment "a3 $1" --parameters "$(python3 -c 'import json,sys;print(json.dumps({"commands":[sys.argv[1]]}))' "$2")" \
        --query Command.CommandId --output text)
  for _ in $(seq 1 100); do
    sleep 3
    st=$(aws ssm get-command-invocation --region "$REGION" --command-id "$cid" --instance-id "$ID" \
         --query Status --output text 2>/dev/null || echo Pending)
    case "$st" in Success|Failed|Cancelled|TimedOut) break ;; esac
  done
  out=$(aws ssm get-command-invocation --region "$REGION" --command-id "$cid" --instance-id "$ID" \
        --query StandardOutputContent --output text 2>/dev/null || true)
  echo "$out"
  [ "$st" = "Success" ] || die "$1 실패 ($st)"
}

CUR=$(run "gitlab url check" "grep -oE \"external_url '[^']+'\" /opt/tools/docker-compose.yml | head -1 | cut -d\\' -f2")
echo "  서버에 적힌 주소 : $CUR"
echo "  바꿀 주소        : $NEW_URL"
[ "${1:-}" = "--check" ] && exit 0
[ "$CUR" = "$NEW_URL" ] && { log "이미 같다 — 할 것 없음"; exit 0; }

read -r -p "GitLab 을 3~5분 멈추고 주소를 바꿀까? (yes 입력) " ans
[ "$ans" = "yes" ] || die "취소"

log "external_url 변경 + GitLab 컨테이너 다시 만들기"
run "gitlab url change" "set -e; cd /opt/tools; cp docker-compose.yml docker-compose.yml.bak-\$(date +%Y%m%d%H%M%S); sed -i \"s#external_url '[^']*'#external_url '$NEW_URL'#\" docker-compose.yml; grep -n external_url docker-compose.yml; docker compose --env-file /opt/tools/.env up -d gitlab"

log "GitLab 이 다시 뜰 때까지 대기 (최대 10분)"
for _ in $(seq 1 40); do
  code=$(curl -s -o /dev/null -w '%{http_code}' -m 10 "$NEW_URL/users/sign_in" || echo 000)
  [ "$code" = "200" ] && { log "완료: $NEW_URL → 200"; break; }
  sleep 15
done
[ "${code:-000}" = "200" ] || warn "아직 응답 없음 ($code). 몇 분 뒤 브라우저로 $NEW_URL 확인"

echo
echo "내 PC 의 저장소 주소도 바꾸기 (있는 것만):"
for r in manifest-repo agent-tools app-repo; do
  [ -d "$HOME/$r/.git" ] && echo "   git -C ~/$r remote set-url origin $NEW_URL/a3/$r.git"
done
echo "   (sync-withwon.sh 는 자동으로 새 주소를 쓴다)"
