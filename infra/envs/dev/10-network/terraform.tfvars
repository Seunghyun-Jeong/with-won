vpc_cidr = "10.10.0.0/16"
azs      = ["ap-northeast-2a", "ap-northeast-2c"]

public_subnets = ["10.10.0.0/24", "10.10.1.0/24"]

# EKS 파드가 VPC IP 를 직접 쓰므로 app 서브넷은 넉넉하게 (/20 = 약 4,000개)
app_subnets = ["10.10.16.0/20", "10.10.32.0/20"]

data_subnets = ["10.10.48.0/24", "10.10.49.0/24"]

# AZ 마다 NAT 1개. 보통은 env.tfvars 의 ha = true 로 켠다 (둘 중 하나라도 true 면 켜짐)
nat_per_az = false

# VPC 내부 전용 DNS. GitLab 은 gitlab.a3.internal 로 접근된다.
private_zone_name = "a3.internal"
