db_instance_class    = "db.t4g.micro"
# MySQL 8.4 LTS (8.0 은 2026-07-31 표준 지원 종료 → 유료 연장 지원 구간이라 사용 금지)
db_engine_version    = "8.4"
db_allocated_storage = 20
db_name              = "relief"
db_username          = "relief_admin"

# Multi-AZ 대기 DB. 보통은 env.tfvars 의 ha = true 로 켠다 (둘 중 하나라도 true 면 켜짐)
rds_multi_az = false

# 개발 기간: 팀원 PC 에서 바로 접속 (20-security 의 db_dev_cidrs, TLS 필수)
# 운영 전환·발표 전에는 false 로 (DB 가 비공개 데이터 서브넷으로 옮겨짐)
db_dev_public = false
