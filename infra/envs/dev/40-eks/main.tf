variable "kubernetes_version" {
  description = "반드시 EKS 표준 지원 중인 버전 (연장 지원 구간은 컨트롤 플레인 요금 6배)"
  type        = string
}

variable "node_instance_type" {
  type    = string
  default = "t3.large"
}

variable "node_min_size" {
  type    = number
  default = 2
}

variable "node_max_size" {
  type    = number
  default = 3
}

variable "node_desired_size" {
  type    = number
  default = 2
}

# ---------------------------------------------------------------------------
# GPU 노드 (로컬 LLM 전용, 2026-11-30 추가)
#   g6e.xlarge = NVIDIA L40S 48GB 1장, vCPU 4, RAM 32GB → Qwen3.8-27B FP8 한 개
#   taint 로 LLM 파드만 올라가게 한다 (일반 앱 파드는 기존 t3.large 노드)
#   ⚠️ 계정의 "Running On-Demand G and VT instances" vCPU 한도가 4 이상이어야 뜬다
# ---------------------------------------------------------------------------
variable "enable_gpu_node" {
  type    = bool
  default = false
}

variable "gpu_instance_type" {
  type    = string
  default = "g6e.xlarge"
}

variable "gpu_node_count" {
  description = "켜 둘 GPU 노드 수 (모델 1개 = GPU 1장). 고정 개수라 Cluster Autoscaler 가 건드리지 않는다"
  type        = number
  default     = 1
}

variable "gpu_disk_size" {
  description = "GPU 노드 디스크(GB). vLLM 이미지(~20GB) + 모델 파일(~30GB/개)"
  type        = number
  default     = 200
}

variable "team_admin_principal_arns" {
  description = "클러스터 관리자 권한을 줄 팀원 IAM 역할/사용자 ARN"
  type        = list(string)
  default     = []
}

data "terraform_remote_state" "network" {
  backend = "s3"
  config = {
    bucket = var.state_bucket
    key    = "${var.env}/10-network/terraform.tfstate"
    region = var.region
  }
}

data "terraform_remote_state" "security" {
  backend = "s3"
  config = {
    bucket = var.state_bucket
    key    = "${var.env}/20-security/terraform.tfstate"
    region = var.region
  }
}

data "terraform_remote_state" "data" {
  backend = "s3"
  config = {
    bucket = var.state_bucket
    key    = "${var.env}/30-data/terraform.tfstate"
    region = var.region
  }
}

locals {
  net          = data.terraform_remote_state.network.outputs
  sec          = data.terraform_remote_state.security.outputs
  dat          = data.terraform_remote_state.data.outputs
  cluster_name = local.prefix

  # 조건식(? :)으로 쓰면 양쪽 객체 모양이 달라 Terraform 이 거부 → for 의 if 로 걸러낸다
  gpu_node_groups = { for k, v in {
    gpu = {
      name           = "${local.cluster_name}-gpu"
      ami_type       = "AL2023_x86_64_NVIDIA" # NVIDIA 드라이버 포함 EKS 이미지
      instance_types = [var.gpu_instance_type]
      capacity_type  = "ON_DEMAND"

      min_size     = var.gpu_node_count
      max_size     = var.gpu_node_count
      desired_size = var.gpu_node_count

      labels = { "a3/role" = "llm" }
      taints = {
        gpu = { key = "nvidia.com/gpu", value = "true", effect = "NO_SCHEDULE" }
      }

      block_device_mappings = {
        xvda = {
          device_name = "/dev/xvda"
          ebs = {
            volume_size           = var.gpu_disk_size
            volume_type           = "gp3"
            encrypted             = true
            delete_on_termination = true
          }
        }
      }
    }
  } : k => v if var.enable_gpu_node }
}

# ===========================================================================
# EKS 클러스터 + 노드 그룹
# ※ terraform-aws-modules/eks v21 기준 입력명. 메이저 버전이 바뀌면 이름이 달라질 수 있으니
#   terraform init 후 validate 로 먼저 확인한다.
# ===========================================================================
module "eks" {
  source  = "terraform-aws-modules/eks/aws"
  version = "21.30.2" # 버전 고정 (2026-11-26)

  name               = local.cluster_name
  kubernetes_version = var.kubernetes_version

  # 표준 지원이 끝나도 비싼 연장 지원(시간당 $0.60)으로 자동 전환되지 않게
  upgrade_policy = {
    support_type = "STANDARD"
  }

  # API: Terraform(내 PC)이 접근해야 하므로 public 을 열되 내 IP 로만 제한
  endpoint_public_access       = true
  endpoint_private_access      = true
  endpoint_public_access_cidrs = var.admin_cidrs

  # Terraform 을 실행한 역할(A3_user01-terraform)에 클러스터 관리자 권한
  enable_cluster_creator_admin_permissions = true

  # 금융 감사 대비 최소 로그 (CloudWatch 수집 비용 최소화)
  # 로그 그룹은 20-security 가 영구 보관 (클러스터를 매일 지워도 감사 로그 유지)
  enabled_log_types           = ["audit"]
  create_cloudwatch_log_group = false

  # Pod Identity 만 쓰므로 IRSA 용 OIDC 공급자는 만들지 않는다
  enable_irsa = false

  # 노드 EC2·디스크·ENI 에도 팀 태그가 붙도록 (provider default_tags 는 ASG 가 띄운 EC2 에 안 붙음)
  tags = {
    Team      = upper(var.team)
    Project   = "finance"
    Env       = var.env
    ManagedBy = "terraform"
  }

  # Kubernetes Secret 을 우리 KMS 키로 한 번 더 암호화
  create_kms_key = false
  encryption_config = {
    provider_key_arn = local.sec.kms_key_arn
    resources        = ["secrets"]
  }

  vpc_id     = local.net.vpc_id
  subnet_ids = local.net.app_subnet_ids

  # 컨트롤 플레인 → 노드 웹훅 포트 (모듈 기본 규칙엔 4443·6443·8443·9443 만 있음)
  #   15017 : istiod 웹훅 (Istio 게이트웨이·waypoint 파드 설정 주입, 설정 검증)
  # 노드끼리 ztunnel HBONE(15008)은 모듈 기본 규칙(노드 간 1025-65535)에 포함
  node_security_group_additional_rules = {
    istio_webhook = {
      description                   = "EKS control plane to istiod webhook"
      protocol                      = "tcp"
      from_port                     = 15017
      to_port                       = 15017
      type                          = "ingress"
      source_cluster_security_group = true
    }
  }

  addons = {
    coredns    = {}
    kube-proxy = {}
    vpc-cni = {
      before_compute = true
      # NetworkPolicy 를 나중에 바로 쓸 수 있도록 미리 켜둔다 (비용 0)
      configuration_values = jsonencode({ enableNetworkPolicy = "true" })
    }
    eks-pod-identity-agent = {
      before_compute = true
    }
    aws-ebs-csi-driver = {
      pod_identity_association = [{
        role_arn        = module.ebs_csi_pod_identity.iam_role_arn
        service_account = "ebs-csi-controller-sa"
      }]
    }
  }

  eks_managed_node_groups = merge({
    default = {
      name           = "${local.cluster_name}-node"
      ami_type       = "AL2023_x86_64_STANDARD"
      instance_types = [var.node_instance_type]
      capacity_type  = "ON_DEMAND"

      min_size     = var.node_min_size
      max_size     = var.node_max_size
      desired_size = var.node_desired_size
    }
  }, local.gpu_node_groups)

  access_entries = {
    for arn in var.team_admin_principal_arns : arn => {
      principal_arn = arn
      policy_associations = {
        admin = {
          policy_arn   = "arn:aws:eks::aws:cluster-access-policy/AmazonEKSClusterAdminPolicy"
          access_scope = { type = "cluster" }
        }
      }
    }
  }
}

# ===========================================================================
# Pod Identity — 파드별 최소 AWS 권한
# ===========================================================================
module "ebs_csi_pod_identity" {
  source  = "terraform-aws-modules/eks-pod-identity/aws"
  version = "2.11.0"

  name                      = "${local.prefix}-ebs-csi"
  attach_aws_ebs_csi_policy = true
  aws_ebs_csi_kms_arns      = [local.sec.kms_key_arn]
}

module "lb_controller_pod_identity" {
  source  = "terraform-aws-modules/eks-pod-identity/aws"
  version = "2.11.0"

  name                            = "${local.prefix}-lb-controller"
  attach_aws_lb_controller_policy = true

  associations = {
    this = {
      cluster_name    = module.eks.cluster_name
      namespace       = "kube-system"
      service_account = "aws-load-balancer-controller"
    }
  }
}

module "external_dns_pod_identity" {
  source  = "terraform-aws-modules/eks-pod-identity/aws"
  version = "2.11.0"

  name                          = "${local.prefix}-external-dns"
  attach_external_dns_policy    = true
  # 툴 도메인(gitlab.<domain>) + 서비스 도메인 2개(채널계·업무계)
  external_dns_hosted_zone_arns = distinct(concat([local.sec.public_zone_arn], values(try(local.sec.app_zone_arns, {}))))

  associations = {
    this = {
      cluster_name    = module.eks.cluster_name
      namespace       = "kube-system"
      service_account = "external-dns"
    }
  }
}

# ---------------------------------------------------------------------------
# 보안 에이전트 (secops/sbom-agent) — SBOM 취약점 감시 + Slack 승인 + 수정 MR  (2026-12-01)
#   앱(relief-backend)과 권한을 분리: SBOM·Bedrock·큐 권한은 여기만 가진다
#   Bedrock 권한은 bedrock.tf (bedrock_models 에 적은 모델만)
# ---------------------------------------------------------------------------
module "secops_pod_identity" {
  source  = "terraform-aws-modules/eks-pod-identity/aws"
  version = "2.11.0"

  name                 = "${local.prefix}-secops"
  attach_custom_policy = true
  policy_statements = [
    {
      sid       = "SbomList"
      actions   = ["s3:ListBucket"]
      resources = [local.dat.sbom_bucket_arn]
    },
    {
      sid       = "SbomRead"
      actions   = ["s3:GetObject"]
      resources = ["${local.dat.sbom_bucket_arn}/apps/*"]
    },
    {
      # 상태(이미 알린 것·MR·승인 기록)는 같은 버킷 state/ 에 저장 → 클러스터를 지워도 이어진다
      sid       = "StateReadWrite"
      actions   = ["s3:GetObject", "s3:PutObject"]
      resources = ["${local.dat.sbom_bucket_arn}/state/*"]
    },
    {
      sid       = "SbomKms"
      actions   = ["kms:Decrypt", "kms:GenerateDataKey"]
      resources = [local.sec.kms_key_arn]
    },
    {
      sid       = "SbomEvents"
      actions   = ["sqs:ReceiveMessage", "sqs:DeleteMessage", "sqs:GetQueueAttributes", "sqs:ChangeMessageVisibility"]
      resources = [local.dat.sbom_events_queue_arn]
    },
    {
      # Slack 봇·앱 토큰, GitLab 토큰 — 사람이 CLI 로 넣어 둔 비밀 하나만 (Terraform state 에 안 남음)
      sid       = "AgentSecret"
      actions   = ["secretsmanager:GetSecretValue"]
      resources = ["arn:aws:secretsmanager:${var.region}:${data.aws_caller_identity.current.account_id}:secret:${local.prefix}/secops/agent-*"]
    },
  ]

  associations = {
    this = {
      cluster_name    = module.eks.cluster_name
      namespace       = "secops"
      service_account = "sbom-agent"
    }
  }
}

# ---------------------------------------------------------------------------
# WITH WON 백엔드 (relief-app/relief-backend) — 증빙 버킷 읽기·쓰기, 샘플 버킷 읽기  (2026-12-06)
#   코드에 AWS 키가 없다: AWS SDK 기본 체인이 Pod Identity 자격 증명을 자동으로 쓴다
#   증빙 삭제는 버전 관리 버킷이라 "삭제 표시"만 남고 30일 안에 되살릴 수 있다
# ---------------------------------------------------------------------------
module "backend_pod_identity" {
  source  = "terraform-aws-modules/eks-pod-identity/aws"
  version = "2.11.0"

  name                 = "${local.prefix}-relief-backend"
  attach_custom_policy = true
  policy_statements = [
    {
      sid       = "DocsList"
      actions   = ["s3:ListBucket"]
      resources = [local.dat.evidence_bucket_arn, local.dat.samples_bucket_arn]
    },
    {
      sid       = "EvidenceReadWrite"
      actions   = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject", "s3:AbortMultipartUpload"]
      resources = ["${local.dat.evidence_bucket_arn}/*"]
    },
    {
      sid       = "SamplesRead"
      actions   = ["s3:GetObject"]
      resources = ["${local.dat.samples_bucket_arn}/*"]
    },
    {
      sid       = "DocsKms"
      actions   = ["kms:Decrypt", "kms:GenerateDataKey"]
      resources = [local.sec.kms_key_arn]
    },
  ]

  associations = {
    this = {
      cluster_name    = module.eks.cluster_name
      namespace       = "relief-app"
      service_account = "relief-backend"
    }
  }
}

# 로컬 LLM(vLLM) — 모델 가중치 버킷 읽기·쓰기 (처음 한 번 Hugging Face → S3 업로드, 이후 S3 → 노드)
module "llm_pod_identity" {
  source  = "terraform-aws-modules/eks-pod-identity/aws"
  version = "2.11.0"

  name                 = "${local.prefix}-llm"
  attach_custom_policy = true
  policy_statements = [
    {
      sid       = "ModelsList"
      actions   = ["s3:ListBucket"]
      resources = [local.dat.llm_models_bucket_arn]
    },
    {
      sid       = "ModelsReadWrite"
      actions   = ["s3:GetObject", "s3:PutObject", "s3:AbortMultipartUpload"]
      resources = ["${local.dat.llm_models_bucket_arn}/*"]
    },
  ]

  associations = {
    this = {
      cluster_name    = module.eks.cluster_name
      namespace       = "agent"
      service_account = "llm"
    }
  }
}

# Grafana 가 CloudWatch 지표(RDS·앱 ALB·툴 EC2)를 읽기 전용으로 조회 → 메인 대시보드 "AWS" 줄
module "grafana_pod_identity" {
  source  = "terraform-aws-modules/eks-pod-identity/aws"
  version = "2.11.0"

  name                 = "${local.prefix}-grafana"
  attach_custom_policy = true
  policy_statements = [
    {
      sid = "CloudWatchRead"
      actions = [
        "cloudwatch:GetMetricData",
        "cloudwatch:GetMetricStatistics",
        "cloudwatch:ListMetrics",
        "cloudwatch:DescribeAlarms",
        "ec2:DescribeInstances",
        "ec2:DescribeRegions",
        "tag:GetResources",
      ]
      resources = ["*"]
    }
  ]

  associations = {
    this = {
      cluster_name    = module.eks.cluster_name
      namespace       = "monitoring"
      service_account = "kube-prometheus-stack-grafana"
    }
  }
}

# Cluster Autoscaler — 파드가 자리가 없어 Pending 이면 노드 그룹(ASG)을 늘리고, 남으면 줄인다
# 권한은 이 클러스터 태그가 붙은 ASG 만 조절 가능하게 모듈이 범위를 좁힌다 (2026-11-25 추가)
module "cluster_autoscaler_pod_identity" {
  source  = "terraform-aws-modules/eks-pod-identity/aws"
  version = "2.11.0"

  name                             = "${local.prefix}-cluster-autoscaler"
  attach_cluster_autoscaler_policy = true
  cluster_autoscaler_cluster_names = [module.eks.cluster_name]

  associations = {
    this = {
      cluster_name    = module.eks.cluster_name
      namespace       = "kube-system"
      service_account = "cluster-autoscaler"
    }
  }
}
