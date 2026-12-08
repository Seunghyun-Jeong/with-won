#!/usr/bin/env bash
# RDS 접속 상태 한 번에 보기 (조회만 — SELECT/SHOW 만 실행, 데이터 안 바꿈) (2026-12-07)
#
#   ./scripts/db-check.sh          한도 · 사용량 · 접속자 IP별 개수 · 로그인 실패 IP
#   ./scripts/db-check.sh full     + 접속 목록 전체
#
# 마스터 계정 비번은 Secrets Manager 에서 받아 이 스크립트 안에서만 쓰고 버린다 (화면 · 파일에 안 남김)
# 접속이 안 되면: RDS 가 비공개(db_dev_public=false)거나 내 IP 가 db_dev_cidrs 에 없는 것
set -euo pipefail

REGION=ap-northeast-2
DB_ID=a3-dev-db

command -v mysql >/dev/null || { echo "mysql 클라이언트가 없어: sudo apt install -y mysql-client"; exit 1; }
command -v jq >/dev/null || { echo "jq 가 없어: sudo apt install -y jq"; exit 1; }

DBHOST=$(aws rds describe-db-instances --region "$REGION" --db-instance-identifier "$DB_ID" \
  --query 'DBInstances[0].Endpoint.Address' --output text)
SECRET_ARN=$(aws rds describe-db-instances --region "$REGION" --db-instance-identifier "$DB_ID" \
  --query 'DBInstances[0].MasterUserSecret.SecretArn' --output text)
SECRET=$(aws secretsmanager get-secret-value --region "$REGION" --secret-id "$SECRET_ARN" \
  --query SecretString --output text)
DBUSER=$(echo "$SECRET" | jq -r .username)
export MYSQL_PWD
MYSQL_PWD=$(echo "$SECRET" | jq -r .password)
unset SECRET
trap 'unset MYSQL_PWD' EXIT

echo "== $DBHOST ($DBUSER)"

q() { mysql -h "$DBHOST" -u "$DBUSER" --ssl-mode=REQUIRED --table -e "$1"; }

echo; echo "== 한도 · 사용량"
q "SELECT
     @@max_connections AS max_connections,
     (SELECT VARIABLE_VALUE FROM performance_schema.global_status WHERE VARIABLE_NAME='Max_used_connections') AS max_used,
     (SELECT VARIABLE_VALUE FROM performance_schema.global_status WHERE VARIABLE_NAME='Threads_connected') AS now_connected;"

echo; echo "== 지금 접속 (계정 · IP별 개수)   10.10.x = EKS 파드 / 그 외 = 외부(팀원 PC 등)"
q "SELECT user, SUBSTRING_INDEX(host, ':', 1) AS ip, COUNT(*) AS conns
   FROM information_schema.processlist
   GROUP BY user, ip ORDER BY conns DESC;"

echo; echo "== 로그인 실패한 IP (상위 10)"
q "SELECT ip, count_authentication_errors AS auth_fail, first_seen, last_seen
   FROM performance_schema.host_cache
   WHERE count_authentication_errors > 0
   ORDER BY count_authentication_errors DESC LIMIT 10;"

if [ "${1:-}" = "full" ]; then
  echo; echo "== 접속 목록 전체"
  q "SELECT user, SUBSTRING_INDEX(host, ':', 1) AS ip, db, command, time AS sec, state
     FROM information_schema.processlist ORDER BY time DESC;"
fi
