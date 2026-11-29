output "app_url" {
  description = "Public URL of the API gateway."
  value       = "http://${aws_eip.host.public_ip}"
}

output "instance_id" {
  description = "EC2 instance id (used by scripts/aws-deploy.sh for SSM)."
  value       = aws_instance.host.id
}

output "ecr_registry" {
  description = "ECR registry hostname."
  value       = local.ecr_registry
}

output "db_endpoint" {
  description = "RDS endpoint (private)."
  value       = aws_db_instance.postgres.address
}
