# Docker and AWS Deployment

## Architecture on AWS

```
Internet ──HTTP :80──> Elastic IP ──> EC2 (Amazon Linux 2023, Docker Compose)
                                       ├─ api-gateway        (published, :80 -> :8080)
                                       ├─ discovery-server   (internal)
                                       ├─ auth / room / reservation / pricing  (internal)
                                       └─ images pulled from ECR (6 repositories)
                                              │
                                              └─ JDBC :5432 ──> RDS PostgreSQL 16 (private, one schema per service)
```

| Piece | Terraform resource | Notes |
|---|---|---|
| Image registry | `aws_ecr_repository` x6 | `hospitality/<service>`, scan on push |
| Database | `aws_db_instance` | PostgreSQL 16, encrypted, not publicly accessible, reachable only from the app security group |
| Host | `aws_instance` + `aws_eip` | t3.medium, IMDSv2 required, encrypted gp3 root volume |
| Access control | `aws_security_group` x2, IAM role | Only port 80 is open; the host role can pull from ECR and use SSM, nothing more |
| Secrets | `random_password` x3 | DB password, JWT secret, internal token; written to `/opt/hospitality/.env` (mode 600) at first boot |

Only the gateway is internet-facing. Eureka and the four business services are on the Docker
network and additionally reject calls without the internal token.

## Run locally with Docker (same images, same PostgreSQL profile)

```bash
docker compose up --build        # first build takes a few minutes
# gateway: http://localhost:8080   Eureka: http://localhost:8761
BASE=http://localhost:8080 ./scripts/demo.sh
docker compose down -v
```

## Deploy to AWS

Prerequisites: an AWS account, AWS CLI configured (`aws configure`), Terraform >= 1.5, Docker.

```bash
cd infra/terraform
terraform init
terraform apply                  # ~10 min, RDS is the slow part; prints app_url

cd ../..
./scripts/aws-deploy.sh          # builds 6 images, pushes to ECR, restarts the stack via SSM
```

Then:

```bash
curl http://<app_url>/actuator/health
BASE=http://<app_url> ./scripts/demo.sh
```

Allow about 90 seconds after deploy for the services to register with Eureka.

Optional variables: `-var aws_region=...`, `-var instance_type=t3.large`, `-var ssh_cidr=<your-ip>/32`.
Without `ssh_cidr` there is no SSH; use `aws ssm start-session --target <instance_id>` instead.

Redeploy after code changes: re-run `./scripts/aws-deploy.sh` (or the **Deploy to AWS** GitHub
Actions workflow). Tear everything down with `terraform destroy` to stop charges.

## CI/CD

- `.github/workflows/ci.yml` — on every push/PR: `mvn verify` (all unit, integration and contract
  tests) and a Docker build of every service.
- `.github/workflows/deploy-aws.yml` — manual: builds, pushes to ECR and triggers the redeploy.
  Needs secrets `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` and variables `AWS_REGION`,
  `EC2_INSTANCE_ID`.

## Known limitations

- Single host: no auto-scaling or multi-AZ failover (a production move would be ECS Fargate behind an ALB with RDS Multi-AZ).
- HTTP only; add an ALB + ACM certificate or CloudFront for HTTPS.
- Terraform state holds the generated secrets, so keep it private (use an encrypted S3 backend for a team).
- Demo accounts are seeded because the `demo` profile is active; remove it from `SPRING_PROFILES_ACTIVE` for real use.
