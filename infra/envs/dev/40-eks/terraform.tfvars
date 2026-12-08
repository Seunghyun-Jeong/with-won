# 표준 지원 중 최신 (EKS 출시 2026-06). describe-cluster-versions 로 한 번 더 확인
kubernetes_version = "1.36"

node_instance_type = "t3.large" # 노드당 파드 35개 (t3.medium 은 17개라 부족)
node_min_size      = 2
node_max_size      = 4 # 3 이면 카나리 중 HPA 증설 파드가 Pending (2026-12-05)
node_desired_size  = 2

# 팀원 클러스터 접근이 필요하면 IAM 역할 ARN 추가
team_admin_principal_arns = []

# 로컬 LLM 용 GPU 노드 (2026-11-30). 지금은 G 인스턴스 vCPU 한도 0 → 꺼 둠 (코드는 유지, 한도 받으면 true)
enable_gpu_node   = false
gpu_instance_type = "g6e.xlarge"
gpu_node_count    = 1

# SBOM 에이전트 LLM — Bedrock 서버리스 (2026-11-30)
#   값 = 서울 추론 프로필 ID: aws bedrock list-inference-profiles --region ap-northeast-2
#   지금은 Nova (바로 사용 가능). Claude 는 서울에서 global 프로필만 있고 FTU 폼 + 약관 동의 필요
#   확인: aws bedrock get-foundation-model-availability --model-id anthropic.claude-haiku-5-5 → agreement AVAILABLE
bedrock_models = {
  main = "global.amazon.nova-2-lite-v1:0" # 수집·분류·요약 (Nova 2 Lite 는 서울에 global 프로필만 있음)
  sub  = "apac.amazon.nova-pro-v1:0"    # P1·P2 조치 가이드
  # Claude 승인 후 (FTU 폼 제출 + 첫 호출 약관 동의 → agreement AVAILABLE)
  # main = "global.anthropic.claude-haiku-5-5"
  # sub  = "global.anthropic.claude-sonnet-5-5"
}
enable_bedrock_endpoint = true
