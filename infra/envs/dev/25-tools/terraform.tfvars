instance_type    = "t3.xlarge"
data_volume_size = 100
gitlab_hostname  = "gitlab"

# Docker Hub 에서 정확한 태그를 확인해서 고정한다 (latest 금지).
#   gitlab/gitlab-ce     19.5.8 (2026-11 긴급 보안 패치 반영)
#   gitlab/gitlab-runner GitLab 과 같은 19.5 라인 (Docker Hub 에서 더 높은 19.5.x 있으면 올려도 됨)
#   sonarqube            예: "<버전>-community" (최신 Community Build 는 PostgreSQL 15~18 지원 → 17 OK)
gitlab_version    = "19.5.8-ce.0"
runner_version    = "v19.5.1"
sonarqube_version = "26.11.0.134175-community"

# 데이터 디렉터리 구조가 바뀐 18 대신 17 고정
postgres_version = "17"

# 로그 서버 (OpenSearch + Dashboards). 둘 다 같은 버전, Docker Hub 에서 태그 확인 후 고정
#   opensearchproject/opensearch:3.9.0 / opensearchproject/opensearch-dashboards:3.9.0
#   (3.10.0 은 2026-11-18 출시 직후라 한 단계 아래로 고정)
logs_instance_type    = "t3.large"
logs_data_volume_size = 30
opensearch_version    = "3.9.0"
