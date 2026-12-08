#!/usr/bin/env bash
# manifest-repo 의 대문자 빈칸(ACCOUNT_ID, CHANNEL_*, WORK_*)을 terraform output 으로 채운다. (2026-12-06)
#
#   ./scripts/manifest-values.sh --switch      # 처음 1회: smoke 앱 → WITH WON 앱으로 교체 + 빈칸 채우기
#   ./scripts/manifest-values.sh               # 빈칸만 다시 채우기 (도메인·인증서·보안그룹이 바뀌었을 때)
#   ./scripts/manifest-values.sh --switch ~/work/manifest-repo   # 저장소 경로를 직접 지정
#
# --switch 가 하는 일 (zip 의 repos/manifest-repo 기준)
#   apps/relief-app/ : zip 과 똑같이 맞춘다 (zip 에 없는 예전 파일 frontend.yaml 등은 지움)
#   apps/agent/      : 업무용 AI 에이전트 삭제 (AI 는 백엔드 안으로 들어감)
#   apps/secops/     : 건드리지 않음 (보안 에이전트, 이미지 태그는 agent-tools CI 가 관리)
# commit · push 는 내용을 확인한 뒤 직접 한다. 45-platform 이 apply 된 뒤에 실행해야 값이 나온다.
set -euo pipefail
source "$(dirname "$0")/lib.sh"

SWITCH=0
if [ "${1:-}" = "--switch" ]; then SWITCH=1; shift; fi
DST="${1:-$HOME/manifest-repo}"
SRC="$ROOT/repos/manifest-repo"

[ -d "$DST/.git" ] || die "$DST 가 Git 저장소가 아님. 먼저 받아 오기:
   git clone https://gitlab.$(tfvar domain)/a3/manifest-repo.git $DST"
command -v python3 >/dev/null || die "python3 가 없어"

if [ -n "$(git -C "$DST" status --porcelain)" ]; then
  git -C "$DST" status --short
  die "$DST 에 commit 안 한 변경이 있음 → commit 하거나 'git -C $DST stash' 후 다시"
fi
log "$DST 최신으로 받기 (git pull)"
git -C "$DST" pull --ff-only

# 1) (--switch) zip 기준으로 앱 폴더 교체
if [ "$SWITCH" = 1 ]; then
  log "apps/relief-app 을 zip 과 똑같이 맞춤"
  mkdir -p "$DST/apps/relief-app"
  while IFS= read -r f; do
    if [ ! -e "$SRC/$f" ]; then git -C "$DST" rm -q -- "$f"; echo "   삭제: $f"; fi
  done < <(git -C "$DST" ls-files apps/relief-app)
  cp -a "$SRC/apps/relief-app/." "$DST/apps/relief-app/"
  if [ -d "$DST/apps/agent" ]; then
    log "apps/agent 삭제 (업무용 AI 에이전트)"
    git -C "$DST" rm -rq -- apps/agent
    rm -rf "$DST/apps/agent"
  fi
fi

# 2) 값 가져오기
log "terraform output 읽기 (45-platform ingress_values)"
tf_init 45-platform >/dev/null
VALUES_JSON=$(terraform -chdir="$(layer_dir 45-platform)" output -json ingress_values 2>/dev/null || true)
[ -n "$VALUES_JSON" ] && [ "$VALUES_JSON" != "null" ] || die "45-platform output ingress_values 가 없음 → ./scripts/infra.sh up 먼저"
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)

# 3) 빈칸 채우기 (값이 비어 있으면 그 칸은 그대로 두고 경고)
python3 - "$DST/apps" "$ACCOUNT_ID" "$VALUES_JSON" <<'PY'
import json, pathlib, sys
root, account, values = pathlib.Path(sys.argv[1]), sys.argv[2], json.loads(sys.argv[3])
values = {"ACCOUNT_ID": account, **values}
# 긴 이름부터 바꾼다 (CHANNEL_HOSTNAME 안에 HOSTNAME 같은 겹침 방지)
keys = sorted(values, key=len, reverse=True)
changed, missing = [], set()
for f in sorted(root.rglob("*.yaml")):
    text = f.read_text()
    new = text
    for k in keys:
        if k in new:
            if values[k]:
                new = new.replace(k, values[k])
            else:
                missing.add(k)
    if new != text:
        f.write_text(new)
        changed.append(str(f.relative_to(root.parent)))
for c in changed:
    print(f"   채움: {c}")
for m in sorted(missing):
    print(f"   [경고] {m} 값이 비어 있어 그대로 둠 (env.tfvars 도메인 설정 확인)")
PY

# 4) 남은 빈칸 확인
left=$(grep -rnoE '\b(ACCOUNT_ID|CHANNEL_[A-Z_]+|WORK_[A-Z_]+)\b' "$DST/apps" --include='*.yaml' || true)
[ -z "$left" ] || { echo "$left"; warn "위 빈칸이 남아 있어 → 이대로 push 하면 배포가 깨진다"; }

echo
if [ -z "$(git -C "$DST" status --porcelain)" ]; then
  log "바뀐 것 없음"
  exit 0
fi
git -C "$DST" add -A
git -C "$DST" status --short
echo
echo "확인 후 올리기:"
echo "   cd $DST"
echo "   git diff --cached        # 내용 보기 (q 로 종료)"
echo "   git commit -m \"WITH WON 앱으로 교체 (백엔드·고객 웹·직원 웹, 도메인 2개)\""
echo "   git push                 # → ArgoCD 가 1~3분 안에 반영"
echo "되돌리기: git -C $DST reset --hard HEAD"
