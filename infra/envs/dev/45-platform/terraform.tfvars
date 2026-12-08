app_hostname       = "app" # env.tfvars 에 channel_domain 이 있으면 안 씀
manifest_repo_path = "a3/manifest-repo"
enable_argocd_repo = true
enable_argocd_apps = true

# WITH WON 백엔드 DB (Secret relief-backend-db, 계정 withwon_app). 2026-12-06
#   2026-12-07 배포 앱만 withwon_copy (PC01~25 시연용 복사본)로 전환. 되돌리려면 "withwon"
backend_db_name = "withwon_copy"

# 서비스 메시 · 점진 배포 (2026-11-26). 켜기 전에 manifest-repo 변경과 순서 확인 → README "서비스 메시 · 점진 배포"
enable_istio         = true
enable_argo_rollouts = true
enable_kiali         = true

# Argo Rollouts Gateway API 플러그인 (GitHub 릴리스 바이너리 linux-amd64 의 sha256)
rollouts_gatewayapi_plugin = {
  version = "v0.18.0"
  sha256  = "b18ffefd53416f3c630d655e938fdf5b5b38bbf724326e20a124556bb134720d"
}

# 알림: Discord(또는 Slack) 웹훅 URL 을 Secrets Manager a3-dev/alertmanager/webhook 에 넣은 뒤 true
#   aws secretsmanager put-secret-value --secret-id a3-dev/alertmanager/webhook --secret-string '<웹훅 URL>'
enable_alert_webhook = true
alert_channel        = "slack" # 또는 "discord"

# Cluster Autoscaler 는 쿠버네티스 마이너 버전(40-eks 의 1.36)과 맞춘다. 차트 기본값(1.37)을 덮어쓴다
cluster_autoscaler_image_tag = "v1.36.2"

chart_versions = {
  aws_load_balancer_controller = "3.6.3"
  external_dns                 = "1.24.0"
  argo_cd                      = "10.18.2"
  argocd_apps                  = "2.0.8"
  kube_prometheus_stack        = "93.9.0"
  # 2026-11-25 추가 (helm search repo <차트> --versions 로 확인한 값)
  metrics_server     = "3.14.0" # app v0.9.0
  cluster_autoscaler = "9.60.0" # 이미지는 위 cluster_autoscaler_image_tag
  fluent_bit         = "0.58.3" # app 5.1.3
  # 2026-11-26 추가 — Istio 1.31 은 쿠버네티스 1.32~1.37 지원 (우리 1.36). 1.32.0 은 막 나온 x.0 이라 보류
  istio         = "1.31.4"
  argo_rollouts = "2.43.12" # app v1.10.2
  kiali_server  = "2.35.0"
  # 2026-11-30 추가
  nvidia_device_plugin = "0.20.2"
}

# ---------------------------------------------------------------------------
# 로컬 LLM (2026-11-30). 40-eks enable_gpu_node = true 와 같이 켠다
#   모델 1개 = GPU 1장. sub 를 켜려면 40-eks gpu_node_count = 2
#   첫 실행은 Hugging Face 에서 받아 S3 에 보관(20~40분), 다음부터는 S3 에서 (수 분)
# ---------------------------------------------------------------------------
enable_llm     = false # GPU 한도 0 → Bedrock 사용. 코드 유지
vllm_image_tag = "v0.34.0"

llm_models = {
  # 메인: Qwen3.8-27B (덴스, Apache 2.0) FP8 → 약 28GB, L40S 48GB 에 문맥 32K 여유
  main = {
    enabled       = true
    hf_id         = "Qwen/Qwen3.8-27B-FP8"
    served_name   = "qwen3.8-27b"
    max_model_len = 32768
    extra_args = [
      "--reasoning-parser=qwen3",
      "--enable-auto-tool-choice",
      "--tool-call-parser=qwen3_coder",
      "--language-model-only", # 비전 인코더 생략 → KV 캐시 여유
    ]
  }
  # 서브: Qwen3.6-35B-A3B (MoE, 활성 3B, 빠름). 공식 FP8 체크포인트 이름 확인 후 켠다 (BF16 은 70GB 라 48GB 에 안 들어감)
  sub = {
    enabled       = false
    hf_id         = "Qwen/Qwen3.6-35B-A3B-FP8"
    served_name   = "qwen3.6-35b-a3b"
    max_model_len = 32768
    extra_args = [
      "--reasoning-parser=qwen3",
      "--enable-auto-tool-choice",
      "--tool-call-parser=qwen3_coder",
      "--language-model-only",
    ]
  }
}

# 로컬 LLM 을 호출할 수 있는 서비스계정 (네임스페이스/이름). 업무용 relief-agent 는 2026-12-06 삭제
llm_clients = ["secops/sbom-agent"]

# ---------------------------------------------------------------------------
# 보안 에이전트 (2026-12-01)
#   배포: manifest-repo apps/secops → ArgoCD. 이미지 태그는 agent-tools CI 가 자동으로 바꾼다 (여기서 안 바꿈)
#   비밀: Secrets Manager a3-dev/secops/agent (Slack·GitLab 토큰) — README "보안 에이전트"
#   아래 값을 바꾸면 apply 후: kubectl -n secops rollout restart deploy/sbom-agent
# ---------------------------------------------------------------------------
enable_secops_agent          = true
secops_app_repo              = "a3/app-repo"
secops_scan_interval_minutes = 60
secops_dry_run               = true # 첫 실행은 알림만. 흐름 확인 후 false → MR·Accept 까지
