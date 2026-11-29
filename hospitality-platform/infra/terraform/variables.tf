variable "aws_region" {
  description = "AWS region to deploy into."
  type        = string
  default     = "ap-south-1"
}

variable "name_prefix" {
  description = "Prefix for resource names."
  type        = string
  default     = "hospitality"
}

variable "instance_type" {
  description = "EC2 size. Six JVMs need about 3 GB, so t3.medium is the practical minimum."
  type        = string
  default     = "t3.medium"
}

variable "db_instance_class" {
  description = "RDS instance class."
  type        = string
  default     = "db.t3.micro"
}

variable "db_name" {
  description = "Database name; each service gets its own schema inside it."
  type        = string
  default     = "hospitality"
}

variable "db_username" {
  description = "RDS master username."
  type        = string
  default     = "hospitality"
}

variable "ssh_cidr" {
  description = "CIDR allowed to SSH to the host. Leave empty to disable SSH (use SSM Session Manager)."
  type        = string
  default     = ""
}

variable "services" {
  description = "Services that get an ECR repository and a container image."
  type        = list(string)
  default = [
    "discovery-server",
    "api-gateway",
    "auth-service",
    "room-service",
    "reservation-service",
    "pricing-service",
  ]
}
