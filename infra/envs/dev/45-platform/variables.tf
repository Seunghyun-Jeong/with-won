# 45-platform 입력 변수 (값은 terraform.tfvars · envs/dev/env.tfvars)

variable "app_hostname" {
  description = "env.tfvars 에 channel_domain 이 없을 때만 쓰는 예전 앱 주소 = <app_hostname>.<domain>"
  type        = string
  default     = "app"
}

variable "manifest_repo_path" {
  description = "GitLab 의 manifest 저장소 경로 (그룹/프로젝트)"
  type        = string
  default     = "a3/manifest-repo"
}

variable "enable_argocd_repo" {
  description = "Secrets Manager a3-dev/argocd/repo 에 Deploy token 을 넣은 뒤 true"
  type        = bool
  default     = false
}

variable "enable_argocd_apps" {
  description = "manifest-repo 에 앱 매니페스트를 올린 뒤 true"
  type        = bool
  default     = false
}

# WITH WON 백엔드가 쓰는 DB 이름 (Secret relief-backend-db, 2026-12-06)
#   팀원 공용 DB 와 같은 DB. 스키마는 백엔드 Flyway(V1~)만 바꾼다
variable "backend_db_name" {
  type    = string
  default = "withwon"
}

variable "enable_alert_webhook" {
  description = "Secrets Manager a3-dev/alertmanager/webhook 에 Discord/Slack 웹훅 URL 을 넣은 뒤 true → 알림 발송 시작"
  type        = bool
  default     = false
}

variable "alert_channel" {
  description = "알림 채널 종류: discord 또는 slack"
  type        = string
  default     = "discord"

  validation {
    condition     = contains(["discord", "slack"], var.alert_channel)
    error_message = "alert_channel 은 discord 또는 slack."
  }
}

variable "cluster_autoscaler_image_tag" {
  description = "Cluster Autoscaler 는 쿠버네티스 마이너 버전과 맞춰야 한다 (1.36 → v1.36.x)"
  type        = string
}

# 차트 버전 (null 이면 최신. 처음 설치 후 helm list 로 확인한 버전을 적어 고정 권장)
variable "chart_versions" {
  type = object({
    aws_load_balancer_controller = optional(string)
    external_dns                 = optional(string)
    argo_cd                      = optional(string)
    argocd_apps                  = optional(string)
    kube_prometheus_stack        = optional(string)
    metrics_server               = optional(string)
    cluster_autoscaler           = optional(string)
    fluent_bit                   = optional(string)
    istio                        = optional(string) # base·istiod·cni·ztunnel 공통 (= Istio 버전)
    argo_rollouts                = optional(string)
    kiali_server                 = optional(string)
    nvidia_device_plugin         = optional(string)
  })
  default = {}
}

# ---------------------------------------------------------------------------
# 서비스 메시 · 점진 배포 (2026-11-26 추가)
# ---------------------------------------------------------------------------
variable "enable_istio" {
  description = "Istio ambient(사이드카 없음) + Gateway API + 입구 게이트웨이·waypoint·mTLS·접근 정책"
  type        = bool
  default     = false
}

variable "enable_argo_rollouts" {
  description = "Argo Rollouts (카나리·블루그린) + 대시보드"
  type        = bool
  default     = false
}

variable "enable_kiali" {
  description = "Kiali (Istio 화면: 서비스 그래프·mTLS·트래픽). enable_istio 가 true 일 때만 의미 있음"
  type        = bool
  default     = false
}

variable "rollouts_gatewayapi_plugin" {
  description = "Argo Rollouts Gateway API 트래픽 분배 플러그인 (버전 + 바이너리 sha256 고정)"
  type = object({
    version = string
    sha256  = string
  })
}

# ---------------------------------------------------------------------------
# 로컬 LLM (vLLM, 2026-11-30 추가)
#   40-eks 의 GPU 노드(enable_gpu_node)가 켜져 있을 때만 실제로 뜬다
#   모델 1개 = GPU 1장. main 만 켜면 GPU 노드 1대, sub 도 켜려면 40-eks gpu_node_count = 2
# ---------------------------------------------------------------------------
variable "enable_llm" {
  type    = bool
  default = false
}

variable "vllm_image_tag" {
  description = "vllm/vllm-openai 이미지 태그 (latest 금지)"
  type        = string
}

variable "llm_models" {
  description = "올릴 모델. key 가 서비스 이름이 된다 → http://llm-<key>.agent.svc:8000/v1"
  type = map(object({
    enabled                = bool
    hf_id                  = string # Hugging Face 모델 ID
    served_name            = string # API 에서 부를 모델 이름
    max_model_len          = number
    gpu_memory_utilization = optional(number, 0.92)
    extra_args             = optional(list(string), [])
  }))
  default = {}
}

variable "llm_clients" {
  description = "로컬 LLM 을 호출할 수 있는 서비스계정 (네임스페이스/이름). 나머지는 메시 접근 정책이 거부"
  type        = list(string)
  default     = ["secops/sbom-agent"]
}

# ---------------------------------------------------------------------------
# 보안 에이전트 (SBOM 취약점 감시 → Slack 알림·승인 → 수정 MR, 2026-12-01)
#   배포: manifest-repo apps/secops → ArgoCD (앱과 같은 GitOps). 이미지 태그는 agent-tools CI 가 자동 수정
#   비밀: Secrets Manager a3-dev/secops/agent (Slack·GitLab 토큰) — README "보안 에이전트"
# ---------------------------------------------------------------------------
variable "enable_secops_agent" {
  description = "ArgoCD 가 manifest-repo apps/secops (보안 에이전트) 를 배포할지. 이미지 태그는 agent-tools CI 가 manifest-repo 에서 자동 수정"
  type        = bool
  default     = true
}

variable "secops_app_repo" {
  description = "수정 MR 을 올릴 앱 저장소 (GitLab 그룹/프로젝트). 레포 안에 backend/ frontend/customer/ frontend/employee/ 폴더"
  type        = string
  default     = "a3/app-repo"
}

variable "secops_app_components" {
  description = "SBOM 자산 이름(ECR 이미지) → 앱 저장소 안 폴더. 여기 없는 자산은 자동 MR 없이 조치 안내만"
  type        = map(string)
  default = {
    "a3-dev-relief-backend"  = "backend"
    "a3-dev-relief-customer" = "frontend/customer"
    "a3-dev-relief-employee" = "frontend/employee"
  }
}

variable "secops_scan_interval_minutes" {
  description = "새로 공개된 취약점 확인 주기 (분). SBOM 업로드 때는 주기와 상관없이 바로 검사"
  type        = number
  default     = 60
}

variable "secops_dry_run" {
  description = "true 면 Slack 알림만 보내고 MR 생성·머지는 하지 않는다 (처음 확인용)"
  type        = bool
  default     = false
}
