variable "power" {
  description = "infra.sh 가 -var power=true/false 로 넘긴다. false 면 NAT·EIP 삭제"
  type        = bool
  default     = true
}

variable "nat_per_az" {
  type    = bool
  default = false
}

variable "vpc_cidr" {
  type = string
}

variable "azs" {
  type = list(string)
}

variable "public_subnets" {
  type = list(string)
}

variable "app_subnets" {
  type = list(string)
}

variable "data_subnets" {
  type = list(string)
}

variable "private_zone_name" {
  type = string
}

module "network" {
  source = "../../../modules/network"

  name              = local.prefix
  region            = var.region
  cidr              = var.vpc_cidr
  azs               = var.azs
  public_subnets    = var.public_subnets
  app_subnets       = var.app_subnets
  data_subnets      = var.data_subnets
  power             = var.power
  nat_per_az        = var.nat_per_az || var.ha # env.tfvars ha=true 면 AZ 마다 NAT
  private_zone_name = var.private_zone_name
}
