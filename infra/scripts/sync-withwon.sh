#!/usr/bin/env bash
# GitHub with-won 의 dev → GitLab a3/app-repo 의 main 으로 그대로 옮긴다 (커밋 기록 포함). (2026-12-06)
#   팀원은 GitHub 에서만 작업 (브랜치 → dev). 배포 기준 = GitHub dev. 배포 테스트할 때 내가 이걸 한 번 돌린다
#   다른 브랜치로 바꾸려면: WITHWON_GITHUB_BRANCH=main ./scripts/sync-withwon.sh
#   GitLab main 에 들어오는 순간 파이프라인(.gitlab-ci.yml)이 자동으로 돈다
#
#   ./scripts/sync-withwon.sh            # 평소: GitHub dev 의 새 커밋만 이어 붙인다 (fast-forward)
#   ./scripts/sync-withwon.sh --first    # 처음 1회: GitLab app-repo 를 GitHub dev 로 덮어쓴다 (예전 smoke 앱 기록 대체)
#   ./scripts/sync-withwon.sh --check    # 옮기지 않고 상태만 본다
#
# --first 전에 GitLab 화면에서 main 보호를 잠깐 풀고(Allowed to force push), 끝나면 다시 막는다
#   app-repo → Settings → Repository → Protected branches → main → "Allowed to force push" 켜기
# 로그인: GitLab 은 아이디 + Personal Access Token(write_repository). 스크립트에 저장하지 않는다
set -euo pipefail
source "$(dirname "$0")/lib.sh"

MODE="${1:-}"
case "$MODE" in ""|--first|--check) ;; *) die "사용법: $0 [--first|--check]" ;; esac

GITHUB_URL="${WITHWON_GITHUB_URL:-https://github.com/Seunghyun-Jeong/with-won.git}"
GITLAB_URL="${WITHWON_GITLAB_URL:-https://gitlab.$(tfvar domain)/a3/app-repo.git}"
WORK="${WITHWON_SYNC_DIR:-$HOME/.cache/a3/with-won-sync.git}"
GH_BRANCH="${WITHWON_GITHUB_BRANCH:-dev}"   # GitHub 쪽 기준 브랜치
BRANCH=main                                # GitLab 쪽 (파이프라인이 도는 기본 브랜치)

# 옮기기 전용 bare 저장소 (작업 폴더 없음 → 내가 고칠 파일이 없어서 꼬일 일이 없다)
if [ ! -d "$WORK" ]; then
  log "옮기기용 저장소 만들기: $WORK"
  mkdir -p "$(dirname "$WORK")"
  git init -q --bare "$WORK"
  git -C "$WORK" remote add github "$GITHUB_URL"
  git -C "$WORK" remote add gitlab "$GITLAB_URL"
fi
git -C "$WORK" remote set-url github "$GITHUB_URL"
git -C "$WORK" remote set-url gitlab "$GITLAB_URL"

log "GitHub $GH_BRANCH 받기"
git -C "$WORK" fetch -q github "+refs/heads/$GH_BRANCH:refs/remotes/github/$GH_BRANCH"
GH=$(git -C "$WORK" rev-parse "refs/remotes/github/$GH_BRANCH")

log "GitLab $BRANCH 받기"
GL=""
# 로그인 실패·주소 오류는 여기서 멈춘다 (main 이 없는 빈 저장소일 때만 "없음"으로 넘어간다)
if ! heads=$(git -C "$WORK" ls-remote --heads gitlab 2>&1); then
  echo "$heads" | tail -3
  die "GitLab 접속 실패 → 아이디·비밀번호(또는 토큰), 주소 $GITLAB_URL 확인"
fi
if echo "$heads" | grep -q "refs/heads/$BRANCH\$"; then
  git -C "$WORK" fetch -q gitlab "+refs/heads/$BRANCH:refs/remotes/gitlab/$BRANCH"
  GL=$(git -C "$WORK" rev-parse "refs/remotes/gitlab/$BRANCH")
fi

echo
echo "  GitHub $GH_BRANCH  : $(git -C "$WORK" log -1 --format='%h %s (%an, %ar)' "$GH")"
if [ -n "$GL" ]; then
  echo "  GitLab $BRANCH : $(git -C "$WORK" log -1 --format='%h %s (%an, %ar)' "$GL")"
else
  echo "  GitLab $BRANCH : (없음)"
fi
echo

# 배포에 필요한 파일이 GitHub 기준 브랜치에 있는지 (배포 파일 PR 이 머지됐는지)
missing=()
for f in .gitlab-ci.yml backend/Dockerfile frontend/customer/Dockerfile frontend/employee/Dockerfile; do
  git -C "$WORK" cat-file -e "$GH:$f" 2>/dev/null || missing+=("$f")
done
if [ ${#missing[@]} -gt 0 ]; then
  warn "GitHub $GH_BRANCH 에 아직 없는 파일: ${missing[*]}"
  warn "→ 배포 파일 PR 이 $GH_BRANCH 에 머지돼야 파이프라인이 제대로 돈다"
fi

if [ "$GH" = "$GL" ]; then
  log "이미 같다 — 옮길 것 없음"
  exit 0
fi

if [ -z "$GL" ] || git -C "$WORK" merge-base --is-ancestor "$GL" "$GH"; then
  if [ -n "$GL" ]; then
    log "새 커밋 $(git -C "$WORK" rev-list --count "$GL..$GH")개를 그대로 이어 붙일 수 있음 (fast-forward)"
  else
    log "GitLab 에 $BRANCH 가 없음 → GitHub 기록 전체($(git -C "$WORK" rev-list --count "$GH")개 커밋)를 그대로 올림"
  fi
  [ "$MODE" = "--check" ] && exit 0
  git -C "$WORK" push gitlab "$GH:refs/heads/$BRANCH"
else
  warn "GitLab $BRANCH 에 GitHub 에 없는 커밋이 있어 이어 붙일 수 없음"
  git -C "$WORK" log --oneline "$GH..$GL" | head -10 | sed 's/^/     GitLab 에만: /'
  [ "$MODE" = "--check" ] && { warn "처음 옮기는 거면 --first 로 덮어쓴다"; exit 0; }
  if [ "$MODE" != "--first" ]; then
    die "처음 옮기는 거면 --first (GitLab main 보호 잠깐 해제 후). 아니면 GitLab 에서 누가 직접 고친 것 → 확인 먼저"
  fi
  echo
  read -r -p "GitLab app-repo $BRANCH 를 GitHub $GH_BRANCH 로 덮어쓸까? (yes 입력) " ans
  [ "$ans" = "yes" ] || die "취소"
  git -C "$WORK" push --force-with-lease="refs/heads/$BRANCH:$GL" gitlab "$GH:refs/heads/$BRANCH" \
    || die "덮어쓰기 실패 → GitLab 에서 main 'Allowed to force push' 를 켰는지 확인"
  warn "끝났으면 GitLab 에서 main 'Allowed to force push' 를 다시 끈다"
fi

echo
log "완료: GitLab $BRANCH = $(git -C "$WORK" rev-parse --short "$GH")  (이미지 태그도 이 값)"
echo "  파이프라인: https://gitlab.$(tfvar domain)/a3/app-repo/-/pipelines"
