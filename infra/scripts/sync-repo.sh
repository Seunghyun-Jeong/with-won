#!/usr/bin/env bash
# zip 의 repos/<이름>/ 을 내 PC 의 GitLab 저장소 폴더로 옮긴다. commit · push 는 내가 확인한 뒤 직접.
#
#   ./scripts/sync-repo.sh agent-tools              # → ~/agent-tools
#   ./scripts/sync-repo.sh manifest-repo            # → ~/manifest-repo
#   ./scripts/sync-repo.sh agent-tools ~/work/at    # 경로를 직접 지정
#
# 저장소마다 옮기는 방식이 다르다
#   agent-tools   : 전부 zip 기준 (zip 에서 지운 파일은 저장소에서도 지운다)
#   app-repo      : (2026-12-06 부터 없음) GitHub with-won 이 원본 → 그 레포에서 직접 PR(dev) → ./scripts/sync-withwon.sh
#   manifest-repo : 없는 파일만 추가한다. 이미 있는 파일은 건드리지 않는다
#                   (실제 저장소에는 인증서 ARN · 계정 ID · CI 가 바꾼 이미지 태그가 들어 있고,
#                    zip 샘플에는 CERTIFICATE_ARN · ACCOUNT_ID 같은 빈칸이 있어서 덮어쓰면 배포가 깨진다)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NAME="${1:-}"
case "$NAME" in
  app-repo)
    echo "app-repo 는 이제 GitHub with-won 이 원본이야."
    echo "  1) with-won 레포에서 브랜치 → 수정(.gitlab-ci.yml·Dockerfile 포함) → dev 로 PR·머지"
    echo "  2) ./scripts/sync-withwon.sh  → GitLab app-repo 로 옮김 → 파이프라인 자동 실행"
    exit 1 ;;
  agent-tools|manifest-repo) ;;
  *) echo "사용법: $0 agent-tools|manifest-repo [저장소 경로]"; exit 1 ;;
esac
SRC="$ROOT/repos/$NAME"
DST="${2:-$HOME/$NAME}"

say()  { printf '==> %s\n' "$*"; }
die()  { printf '❌ %s\n' "$*" >&2; exit 1; }

[ -d "$SRC" ] || die "zip 에 repos/$NAME 이 없음: $SRC"
if [ ! -d "$DST/.git" ]; then
  die "$DST 가 Git 저장소가 아님. 먼저 받아 오기:
   git clone https://gitlab.$(grep -E '^[[:space:]]*domain[[:space:]]*=' "$ROOT/envs/dev/env.tfvars" | sed -E 's/^[^=]*=[[:space:]]*"?([^"]*)"?.*/\1/')/a3/$NAME.git $DST"
fi

# 1) 저장소가 깨끗하고 최신인지 (내가 고친 걸 덮어쓰지 않게)
if [ -n "$(git -C "$DST" status --porcelain)" ]; then
  git -C "$DST" status --short
  die "$DST 에 commit 안 한 변경이 있음 → commit 하거나 'git -C $DST stash' 후 다시"
fi
say "$DST 최신으로 받기 (git pull)"
git -C "$DST" pull --ff-only

# 2) 옮기기
case "$NAME" in
  agent-tools)
    say "zip → $DST 전체 복사"
    cp -a "$SRC/." "$DST/"
    # zip 에 없는 파일은 저장소에서도 지운다 (Git 이 관리하는 파일만)
    removed=0
    while IFS= read -r f; do
      if [ ! -e "$SRC/$f" ]; then
        git -C "$DST" rm -q -- "$f"; echo "   삭제: $f"; removed=$((removed + 1))
      fi
    done < <(git -C "$DST" ls-files)
    [ "$removed" -gt 0 ] || true
    ;;
  manifest-repo)
    say "zip → $DST 에 없는 파일만 추가 (있는 파일은 그대로)"
    added=0; skipped=0
    while IFS= read -r -d '' f; do
      rel="${f#"$SRC"/}"
      if [ -e "$DST/$rel" ]; then
        if ! cmp -s "$f" "$DST/$rel"; then echo "   그대로 둠 (실제 값이 들어 있을 수 있음): $rel"; skipped=$((skipped + 1)); fi
      else
        mkdir -p "$(dirname "$DST/$rel")"; cp "$f" "$DST/$rel"; echo "   추가: $rel"; added=$((added + 1))
      fi
    done < <(find "$SRC" -type f -print0)
    say "추가 ${added}개 · 그대로 둔 파일 ${skipped}개"
    [ "$skipped" -eq 0 ] || echo "   → 그대로 둔 파일에 꼭 반영할 내용이 있으면: diff $SRC/<파일> $DST/<파일> 로 보고 손으로 고친다"
    ;;
esac

# 3) 결과 보여 주고 끝 (push 는 직접)
echo
if [ -z "$(git -C "$DST" status --porcelain)" ]; then
  say "바뀐 것 없음 — 저장소가 이미 zip 과 같다"
  exit 0
fi
say "바뀐 파일"
git -C "$DST" add -A
git -C "$DST" status --short
echo
echo "확인 후 올리기:"
echo "   cd $DST"
echo "   git diff --cached        # 내용 보기 (q 로 종료)"
echo "   git commit -m \"<무엇을 바꿨는지>\""
echo "   git push"
echo "되돌리기: git -C $DST reset --hard HEAD"
