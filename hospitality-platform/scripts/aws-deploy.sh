#!/usr/bin/env bash
# Build all six images, push them to ECR and tell the EC2 host to pull and restart.
# Prerequisites: AWS CLI configured, Docker running, `terraform apply` already done in infra/terraform.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TF_DIR="$ROOT/infra/terraform"
TAG="${IMAGE_TAG:-latest}"

REGISTRY="$(terraform -chdir="$TF_DIR" output -raw ecr_registry)"
INSTANCE_ID="$(terraform -chdir="$TF_DIR" output -raw instance_id)"
APP_URL="$(terraform -chdir="$TF_DIR" output -raw app_url)"
REGION="${AWS_REGION:-$(aws configure get region || echo ap-south-1)}"

SERVICES=(discovery-server api-gateway auth-service room-service reservation-service pricing-service)

echo "== Logging in to ECR ($REGISTRY) =="
aws ecr get-login-password --region "$REGION" | docker login --username AWS --password-stdin "$REGISTRY"

for svc in "${SERVICES[@]}"; do
  echo "== Building and pushing $svc =="
  docker build --build-arg MODULE="$svc" -t "$REGISTRY/hospitality/$svc:$TAG" "$ROOT"
  docker push "$REGISTRY/hospitality/$svc:$TAG"
done

echo "== Restarting the stack on $INSTANCE_ID =="
CMD_ID="$(aws ssm send-command --region "$REGION" --instance-ids "$INSTANCE_ID" \
  --document-name AWS-RunShellScript --parameters 'commands=["/opt/hospitality/deploy.sh"]' \
  --query 'Command.CommandId' --output text)"
aws ssm wait command-executed --region "$REGION" --command-id "$CMD_ID" --instance-id "$INSTANCE_ID" || true
aws ssm get-command-invocation --region "$REGION" --command-id "$CMD_ID" --instance-id "$INSTANCE_ID" \
  --query '{Status:Status,Output:StandardOutputContent}' --output text | tail -n 15

echo
echo "Deployed. Services need about 90 seconds to register with Eureka."
echo "Health:  curl $APP_URL/actuator/health"
echo "Demo:    BASE=$APP_URL ./scripts/demo.sh"
