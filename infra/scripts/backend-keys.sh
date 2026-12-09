#!/usr/bin/env bash
# 백엔드 API 키를 Secrets Manager a3-dev/relief/backend-api 에 채운다. (2026-12-06)
#   JWT 서명 키(WITHWON_JWT_SECRET)는 Terraform 이 이미 만들어 둠 → 여기선 안 묻는다
#   CLOVA OCR·Speech, Claude 키, 법령 조회 OC(직원 웹용, 2026-12-09)를 하나씩 묻는다. 입력값은 화면·명령 기록·로그에 남지 않는다
#   그냥 Enter = 기존 값 유지 (일부만 바꿀 때)
#
#   ./scripts/backend-keys.sh            # 입력
#   ./scripts/backend-keys.sh --status   # 어느 칸이 채워졌는지만 (값은 안 보여 줌)
#
# 채운 뒤 쿠버네티스에 반영: ./scripts/infra.sh up --yes
#   → 이미 떠 있는 백엔드는 kubectl argo rollouts restart relief-backend -n relief-app
#   → LAW_OPEN_API_OC 를 바꿨으면 kubectl argo rollouts restart relief-employee -n relief-app
set -euo pipefail
source "$(dirname "$0")/lib.sh"

REGION=$(tfvar region)
SECRET_ID="$(tfvar team)-$(tfvar env)/relief/backend-api"
KEYS=(OCR_API_URL OCR_API_KEY SPEECH_API_URL SPEECH_API_KEY ANTHROPIC_API_KEY LAW_OPEN_API_OC)

current=$(aws secretsmanager get-secret-value --region "$REGION" --secret-id "$SECRET_ID" \
  --query SecretString --output text 2>/dev/null) \
  || die "$SECRET_ID 가 없음 → ./scripts/infra.sh up 먼저 (20-security 가 만든다)"

show_status() {
  CURRENT="$current" python3 - "$@" <<'PY'
import json, os, sys
d = json.loads(os.environ["CURRENT"])
for k in ["WITHWON_JWT_SECRET"] + sys.argv[1:]:
    print(f"  {'✅' if d.get(k) else '⬜'} {k}")
PY
}

if [ "${1:-}" = "--status" ]; then
  echo "$SECRET_ID"
  show_status "${KEYS[@]}"
  exit 0
fi

echo "$SECRET_ID — 그냥 Enter 는 기존 값 유지"
echo "  OCR_API_URL    : CLOVA OCR > Domain > API Gateway 연동의 Invoke URL"
echo "  SPEECH_API_URL : CLOVA Speech 빌더 > 연동 정보의 Invoke URL (끝에 /recognizer/upload 붙이지 않음)"
echo "  *_KEY          : 각 콘솔의 Secret Key, Claude 는 platform.claude.com 의 API 키"
echo "  LAW_OPEN_API_OC: 국가법령정보 공동활용(open.law.go.kr) 신청 때 받은 OC 값 (직원 웹 법령 조회 전용)"
echo

tmp_in=$(mktemp); tmp_out=$(mktemp)
chmod 600 "$tmp_in" "$tmp_out"
trap 'rm -f "$tmp_in" "$tmp_out"' EXIT

for k in "${KEYS[@]}"; do
  read -r -s -p "  $k: " v; echo
  printf '%s\t%s\n' "$k" "$v" >> "$tmp_in"
done

CURRENT="$current" python3 - "$tmp_in" "$tmp_out" <<'PY'
import json, os, sys
d = json.loads(os.environ["CURRENT"])
changed = []
with open(sys.argv[1]) as f:
    for line in f:
        k, _, v = line.rstrip("\n").partition("\t")
        v = v.strip()
        if v:
            d[k] = v
            changed.append(k)
with open(sys.argv[2], "w") as f:
    json.dump(d, f)
print("  바뀐 칸: " + (", ".join(changed) if changed else "없음"))
PY

aws secretsmanager put-secret-value --region "$REGION" --secret-id "$SECRET_ID" \
  --secret-string "file://$tmp_out" >/dev/null
current=$(cat "$tmp_out")
log "저장 완료"
show_status "${KEYS[@]}"
echo
echo "쿠버네티스 반영: ./scripts/infra.sh up --yes"
echo "  (백엔드가 이미 떠 있으면 그다음) kubectl argo rollouts restart relief-backend -n relief-app"
echo "  (LAW_OPEN_API_OC 를 바꿨으면)      kubectl argo rollouts restart relief-employee -n relief-app"