# 모든 레이어가 공통으로 쓰는 값. scripts/infra.sh 가 -var-file 로 넘긴다.
# 아래 값 중 채우지 않은 칸(대문자 표시)이 있으면 infra.sh 가 실행을 멈춘다.

team   = "a3"
env    = "dev"
region = "ap-northeast-2"

# bootstrap 출력값(tfstate_bucket)을 그대로 넣는다.
state_bucket = "a3-finance-tfstate-541271671655"

# 툴(GitLab) 도메인 → gitlab.<domain>. 2026-12-06 zmfltmvl.co.kr → withwon.site (업무계 도메인과 같이 씀)
#   바꾼 뒤 서버 쪽 주소도 한 번 바꿔야 한다: ./scripts/gitlab-url.sh
domain = "withwon.site"

# 서비스 도메인 (2026-12-06, 가비아 → Route 53 NS 위임 완료)
#   채널계: 피해자 고객 웹 (전체 공개)   업무계: 직원 심사 웹 (허용 IP 만)
channel_domain = "volpino.site"
work_domain    = "withwon.site"

# 업무계(withwon.site) ALB 허용 IP. 비우면 admin_cidrs 와 같다
#   팀원·시연 PC 추가: ["1.2.3.4/32", ...]   시연 때 잠깐 전체 공개: ["0.0.0.0/0"]
employee_allowed_cidrs = []

# EKS API 에 접속할 내 공인 IP (curl -s https://checkip.amazonaws.com 결과 + /32)
admin_cidrs = []  # 실제 값은 로컬에만 (EKS API · 업무 ALB 허용 IP)

# 고가용성(Multi-AZ) 운영 모드. 발표·시연·운영 전환 때 true → ./scripts/infra.sh up
#   NAT AZ 별 2개 + RDS Multi-AZ (AZ 하나가 죽어도 1~2분 내 자동 전환). 끄면 NAT 1개·Single-AZ
ha = true
