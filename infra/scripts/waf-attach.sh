#!/usr/bin/env bash
# 채널 ALB · 업무 ALB 에 WAF 를 붙인다 (2026-12-08)
#
#   ./scripts/waf-attach.sh            # manifest-repo ingress.yaml 두 Ingress 에 wafv2-acl-arn 어노테이션 넣기
#   ./scripts/waf-attach.sh --detach   # 값을 none 으로 바꿔 ALB 에서 WAF 떼기
#     (어노테이션을 그냥 지우면 LB Controller 는 기존 연결을 그대로 둔다 → 반드시 none)
#   ./scripts/waf-attach.sh --detach ~/work/manifest-repo   # 저장소 경로 직접 지정
#
# WAF 자체는 20-security(waf.tf)가 만든다 → infra.sh up 이 먼저 apply 한다.
# 이 스크립트는 ARN 을 읽어 ~/manifest-repo 에 넣기만 하고, commit · push 는 확인 후 직접 한다.
# 이미 들어가 있으면 값만 최신으로 맞춘다 (몇 번 돌려도 같음). 다른 줄(이미지 태그 등)은 건드리지 않는다.
# manifest-values.sh --switch 를 다시 돌리면 ingress.yaml 이 zip 기준으로 돌아가 어노테이션이 빠진다 → 이 스크립트를 다시 실행.
set -euo pipefail
source "$(dirname "$0")/lib.sh"

DETACH=0
if [ "${1:-}" = "--detach" ]; then DETACH=1; shift; fi
DST="${1:-$HOME/manifest-repo}"
FILE="$DST/apps/relief-app/ingress.yaml"

[ -d "$DST/.git" ] || die "$DST 가 Git 저장소가 아님"
[ -f "$FILE" ] || die "$FILE 가 없음"
command -v python3 >/dev/null || die "python3 가 없어"

log "$DST 최신으로 받기 (git pull)"
git -C "$DST" pull --ff-only

ARNS='{}'
if [ "$DETACH" = 0 ]; then
  log "20-security output 읽기 (waf_acl_arns)"
  tf_init 20-security
  ARNS=$(terraform -chdir="$(layer_dir 20-security)" output -json waf_acl_arns 2>/dev/null || true)
  [ -n "$ARNS" ] && [ "$ARNS" != "null" ] || die "waf_acl_arns 가 없음 → 20-security 에 waf.tf 가 apply 됐는지 확인 (./scripts/infra.sh up)"
fi

python3 - "$FILE" "$DETACH" "$ARNS" <<'PY'
import json, re, sys
path, detach, arns = sys.argv[1], sys.argv[2] == "1", json.loads(sys.argv[3])
key = "alb.ingress.kubernetes.io/wafv2-acl-arn"
targets = {"relief-channel": "channel", "relief-work": "work"}

docs = open(path).read().split("\n---\n")
done = set()
for i, doc in enumerate(docs):
    m = re.search(r"^kind: Ingress\s*$", doc, re.M) and re.search(r"^  name: (\S+)\s*$", doc, re.M)
    if not m or m.group(1) not in targets:
        continue
    name = m.group(1)
    lines = [l for l in doc.split("\n") if not l.strip().startswith(key + ":")]  # 기존 줄은 지우고 다시 넣는다
    if detach:
        value = "none"
    else:
        value = arns.get(targets[name], "")
        if not value.startswith("arn:aws:wafv2:"):
            sys.exit(f"[중단] {targets[name]} WAF ARN 이 이상함: {value!r}")
    at = next((n for n, l in enumerate(lines) if l.strip().startswith("alb.ingress.kubernetes.io/security-groups:")), None)
    if at is None:
        sys.exit(f"[중단] {name} 에 security-groups 어노테이션이 없어 넣을 위치를 못 찾음")
    lines.insert(at + 1, f"    {key}: {value}")
    docs[i] = "\n".join(lines)
    done.add(name)

missing = set(targets) - done
if missing:
    sys.exit(f"[중단] ingress.yaml 에서 못 찾은 Ingress: {', '.join(sorted(missing))}")
open(path, "w").write("\n---\n".join(docs))
for name in sorted(done):
    print(f"   {'none 으로 뗌' if detach else 'ARN 넣음'}: {name}")
PY

echo
if [ -z "$(git -C "$DST" status --porcelain -- apps/relief-app/ingress.yaml)" ]; then
  log "바뀐 것 없음 (이미 반영된 상태)"
  exit 0
fi
git -C "$DST" --no-pager diff -- apps/relief-app/ingress.yaml
echo
echo "확인 후 올리기:"
echo "   cd $DST"
if [ "$DETACH" = 0 ]; then
  echo "   git commit -am \"WAF 연결 (채널·업무 ALB)\""
else
  echo "   git commit -am \"WAF 연결 해제 (채널·업무 ALB)\""
fi
echo "   git push                 # → ArgoCD 가 1~3분 안에 반영 → LB Controller 가 ALB 에 붙이거나 뗀다"
echo "되돌리기: git -C $DST checkout -- apps/relief-app/ingress.yaml"
