output "vpc_id" {
  value = module.network.vpc_id
}

output "vpc_cidr" {
  value = module.network.vpc_cidr
}

output "azs" {
  value = module.network.azs
}

output "public_subnet_ids" {
  value = module.network.public_subnet_ids
}

output "app_subnet_ids" {
  value = module.network.app_subnet_ids
}

output "app_subnet_cidrs" {
  value = module.network.app_subnet_cidrs
}

output "data_subnet_ids" {
  value = module.network.data_subnet_ids
}

output "private_zone_id" {
  value = module.network.private_zone_id
}

output "private_zone_name" {
  value = module.network.private_zone_name
}

output "nat_public_ips" {
  value = module.network.nat_public_ips
}
