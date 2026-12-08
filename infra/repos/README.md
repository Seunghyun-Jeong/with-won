# repos — GitLab 저장소별 원본

| 폴더 | GitLab 저장소 | 옮기는 방식 (`../scripts/sync-repo.sh <이름>`) |
|---|---|---|
| `agent-tools/` | a3/agent-tools | 전부 zip 기준 (지운 파일도 반영) |
| `manifest-repo/` | a3/manifest-repo | 없는 파일만 추가 (실제 값·CI 태그 보호). WITH WON 앱 첫 교체는 `../scripts/manifest-values.sh --switch` |

여기 파일을 고치면 → 새 zip → `sync-repo.sh` → 저장소에서 commit · push.
저장소에서 직접 고친 내용은 다음 zip 에 반영해 달라고 말할 것 (agent-tools 는 zip 기준으로 덮어쓴다).

앱 코드·`.gitlab-ci.yml`·Dockerfile 은 여기 없다 → GitHub `with-won` 이 원본 (dev 에 PR → `../scripts/sync-withwon.sh`). 2026-12-06 옛 사본 `app-repo/` 삭제
