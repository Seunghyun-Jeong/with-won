# ===========================================================================
# 앱이 쓸 값 — DB 접속 정보, API 키, 설정, Ingress 설정값
#   백엔드 파드(manifest-repo apps/relief-app/backend.yaml)가 아래 3개를 envFrom 으로 받는다
#     relief-backend-db   (Secret)    DB 접속 — withwon DB, withwon_app 계정
#     relief-backend-api  (Secret)    JWT·CLOVA·Claude 키 — Secrets Manager a3-dev/relief/backend-api
#     relief-backend-env  (ConfigMap) 리전·S3 버킷 등 비밀이 아닌 설정
#   직원 웹 파드(employee.yaml)는 relief-employee-law-api (Secret) 하나만 받는다 — 법령 조회 키 (2026-12-09)
#   값을 바꾼 뒤: ./scripts/infra.sh up → kubectl argo rollouts restart relief-backend(또는 relief-employee) -n relief-app
# ===========================================================================
# WITH WON 백엔드 DB 접속 — withwon DB, withwon_app 계정
#   백엔드 DataSourceConfig 가 DB_HOST·DB_PORT·DB_NAME·DB_USERNAME·DB_PASSWORD 를 직접 읽는다 (기본값 없음, 없으면 기동 실패)
#   WITHWON_DB_* 는 application.properties(spring.datasource.*) 쪽 — 같은 값으로 같이 넣어 둔다
resource "kubernetes_secret_v1" "relief_backend_db" {
  metadata {
    name      = "relief-backend-db"
    namespace = kubernetes_namespace_v1.this["relief-app"].metadata[0].name
  }

  data = {
    DB_HOST             = local.db.db_address
    DB_PORT             = tostring(local.db.db_port)
    DB_NAME             = var.backend_db_name
    DB_USERNAME         = local.db_app.username
    DB_PASSWORD         = local.db_app.password
    WITHWON_DB_URL      = local.db_jdbc_url
    WITHWON_DB_USERNAME = local.db_app.username
    WITHWON_DB_PASSWORD = local.db_app.password
  }
}

# 같은 금고(a3-dev/relief/backend-api)에 넣되 직원 웹만 쓰는 키 → 백엔드 Secret 에서는 뺀다 (파드별 최소 권한)
locals {
  employee_api_keys = ["LAW_OPEN_API_OC"]
}

# JWT 서명 키(Terraform 이 생성) + CLOVA OCR·Speech + Claude API 키 (사람이 1회 채움)
#   키 이름이 그대로 환경변수 이름 → 백엔드 .env.example 과 같다
resource "kubernetes_secret_v1" "relief_backend_api" {
  metadata {
    name      = "relief-backend-api"
    namespace = kubernetes_namespace_v1.this["relief-app"].metadata[0].name
  }

  data = { for k, v in local.backend_api : k => v if v != "" && !contains(local.employee_api_keys, k) }
}

# 직원 웹(Next.js 서버) 전용 — 법령·판례 조회(/support/legal-reference)가 쓰는 국가법령정보 Open API 인증값(OC) (2026-12-09)
#   값은 ./scripts/backend-keys.sh 로 채운다. 비어 있으면 Secret 은 빈 채로 만들어지고 조회만 503
#   이름은 with-won infra(팀원 77f9bad)와 맞춤: manifest employee.yaml 의 secretKeyRef relief-employee-law-api
resource "kubernetes_secret_v1" "relief_employee_api" {
  metadata {
    name      = "relief-employee-law-api"
    namespace = kubernetes_namespace_v1.this["relief-app"].metadata[0].name
  }

  data = { for k, v in local.backend_api : k => v if v != "" && contains(local.employee_api_keys, k) }
}

resource "kubernetes_config_map_v1" "relief_backend_env" {
  metadata {
    name      = "relief-backend-env"
    namespace = kubernetes_namespace_v1.this["relief-app"].metadata[0].name
  }

  data = {
    AWS_REGION = var.region
    # 증빙 원본 저장소 = S3 (백엔드 S3EvidenceStorage, with-won #123)
    WITHWON_EVIDENCE_STORAGE   = "s3"
    WITHWON_EVIDENCE_S3_BUCKET = local.db.evidence_bucket
    # 시연용·과거 사건 서류 원본 (읽기 전용)
    WITHWON_SAMPLES_S3_BUCKET = local.db.samples_bucket
  }
}

# manifest-repo 의 Ingress 어노테이션에 넣을 값 참고용 (인증서 ARN, ALB SG, 호스트명)
#   kubectl -n relief-app get cm ingress-settings -o yaml  또는  terraform output ingress_values
resource "kubernetes_config_map_v1" "ingress_settings" {
  metadata {
    name      = "ingress-settings"
    namespace = kubernetes_namespace_v1.this["relief-app"].metadata[0].name
  }

  data = {
    channel_hostname        = local.channel_fqdn
    channel_certificate_arn = local.channel_cert_arn
    channel_alb_sg_id       = local.sec.alb_app_sg_id
    work_hostname           = local.work_fqdn
    work_certificate_arn    = local.work_cert_arn
    work_alb_sg_id          = local.sec.alb_work_sg_id
  }
}