# 개발 기간: 전부 허용 → 나중에 ["<아카데미IP>/32"] → 최종 [] (SSM 전용)
gitlab_allowed_cidrs = []  # 실제 값은 로컬에만

# 아카데미 계정에 이미 CloudTrail 이 있으면 false 로 (두 번째 트레일부터 유료)
enable_cloudtrail = true

log_retention_days = 90

# 개발 기간: 어디서든 RDS 3306 직접 접속 허용 (30-data 의 db_dev_public = true 와 같이 사용)
#   보호: TLS 필수 + 앱 전용 계정 + 긴 비번. 좁히려면 ["<IP>/32"], 발표·운영 전에는 [] 로
db_dev_cidrs = []
