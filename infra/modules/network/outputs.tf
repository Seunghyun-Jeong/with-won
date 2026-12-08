output "vpc_id" {
  value = aws_vpc.this.id
}

output "vpc_cidr" {
  value = aws_vpc.this.cidr_block
}

output "azs" {
  value = var.azs
}

output "public_subnet_ids" {
  value = aws_subnet.public[*].id
}

output "app_subnet_ids" {
  value = aws_subnet.app[*].id
}

output "app_subnet_cidrs" {
  value = aws_subnet.app[*].cidr_block
}

output "data_subnet_ids" {
  value = aws_subnet.data[*].id
}

output "private_route_table_ids" {
  value = aws_route_table.private[*].id
}

output "private_zone_id" {
  value = aws_route53_zone.internal.zone_id
}

output "private_zone_name" {
  value = aws_route53_zone.internal.name
}

output "nat_public_ips" {
  value = aws_eip.nat[*].public_ip
}
