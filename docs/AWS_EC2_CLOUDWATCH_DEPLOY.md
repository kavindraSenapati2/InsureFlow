# AWS EC2 & CloudWatch Deployment Guide

This guide describes how to deploy the InsureFlow stack on an AWS EC2 instance using Docker Compose and stream structured JSON logs and host metrics to Amazon CloudWatch.

## 1. Prerequisites & Instance Sizing

- **Recommended EC2 Instance**: `t3.medium` (2 vCPU, 4 GB RAM) or `t3.large` (8 GB RAM if running Jaeger alongside Kafka, MySQL, PostgreSQL, 3 Spring Boot services, and Nginx).
- **OS**: Amazon Linux 2023 or Ubuntu 24.04 LTS (`x86_64`), with at least 30 GB GP3 EBS root volume.
- **Security Group Rules**:
  - Inbound `TCP 80` / `443` from `0.0.0.0/0` (or from an Application Load Balancer security group).
  - Inbound `TCP 22` restricted to your administrator CIDR only.
  - Keep ports `3306`, `5432`, `9092`, `8081`, `8082`, `8083`, `16686` **closed** to public traffic (Docker Compose services communicate over the internal bridge network).

## 2. IAM Role for CloudWatch & SSM

Attach an IAM Instance Profile to the EC2 instance containing:
- Managed policy `CloudWatchAgentServerPolicy` (allows CloudWatch Agent and Docker `awslogs` driver to create log groups/streams and push metrics/logs).
- Optional read-only `AmazonSSMReadOnlyAccess` (scoped to `/insureflow/*` parameters) if retrieving `JWT_SECRET` and database passwords from AWS SSM Parameter Store instead of storing them manually in `.env`.

## 3. Provision Docker & Clone Repository

On Ubuntu 24.04 / Amazon Linux 2023:

```bash
# Install Docker and Docker Compose plugin (Amazon Linux 2023 example)
sudo dnf update -y
sudo dnf install -y docker git amazon-cloudwatch-agent
sudo systemctl enable --now docker
sudo usermod -aG docker ec2-user

# Install Compose v2 plugin if not bundled
mkdir -p ~/.docker/cli-plugins
curl -SL https://github.com/docker/compose/releases/latest/download/docker-compose-linux-x86_64 \
  -o ~/.docker/cli-plugins/docker-compose
chmod +x ~/.docker/cli-plugins/docker-compose

# Clone InsureFlow
git clone https://github.com/kavindraSenapati2/InsureFlow.git
cd InsureFlow
cp .env.example .env
```

Generate strong production values in `.env` (never reuse dev passwords):

```bash
openssl rand -base64 48   # set as JWT_SECRET in .env
```

## 4. Configure CloudWatch Logs & Metrics

### Option A: Docker `awslogs` Logging Driver (Per Container)

Add a logging override file `docker-compose.prod.yml` so every Spring Boot service streams its JSON stdout directly to CloudWatch Logs:

```yaml
services:
  policy-service:
    logging:
      driver: awslogs
      options:
        awslogs-region: us-east-1
        awslogs-group: /insureflow/policy-service
        awslogs-create-group: "true"
        awslogs-stream: ec2-policy
  claims-service:
    logging:
      driver: awslogs
      options:
        awslogs-region: us-east-1
        awslogs-group: /insureflow/claims-service
        awslogs-create-group: "true"
        awslogs-stream: ec2-claims
  notification-service:
    logging:
      driver: awslogs
      options:
        awslogs-region: us-east-1
        awslogs-group: /insureflow/notification-service
        awslogs-create-group: "true"
        awslogs-stream: ec2-notifications
```

### Option B: CloudWatch Agent for Host CPU, Memory & Disk Metrics

Create `/opt/aws/amazon-cloudwatch-agent/etc/amazon-cloudwatch-agent.json`:

```json
{
  "metrics": {
    "namespace": "InsureFlow/EC2",
    "metrics_collected": {
      "mem": {
        "measurement": ["mem_used_percent"],
        "metrics_collection_interval": 60
      },
      "disk": {
        "measurement": ["used_percent"],
        "metrics_collection_interval": 60,
        "resources": ["/"]
      }
    }
  }
}
```

Start the agent:

```bash
sudo /opt/aws/amazon-cloudwatch-agent/bin/amazon-cloudwatch-agent-ctl \
  -a fetch-config -m ec2 -s \
  -c file:/opt/aws/amazon-cloudwatch-agent/etc/amazon-cloudwatch-agent.json
```

## 5. Launch the Stack & Verify Health

```bash
docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build
docker compose ps

# Verify Actuator health endpoints locally on the host
curl -fsS http://localhost:8081/actuator/health
curl -fsS http://localhost:8082/actuator/health
curl -fsS http://localhost:8083/actuator/health
```

For HTTPS in production, place an AWS Application Load Balancer (ACM certificate on port `443` forwarding to EC2 port `3000`) or Caddy/Nginx reverse proxy with Let's Encrypt in front of the `frontend` container.

## 6. CloudWatch Logs Insights Queries & Alarms

Because services log structured JSON via `logstash-logback-encoder`, you can query across all three log groups in **CloudWatch Logs Insights**:

- **Trace one request across Policy, Claims, and Notification services**:
  ```sql
  fields @timestamp, service, level, correlationId, traceId, message
  | filter correlationId = "YOUR-CORRELATION-ID"
  | sort @timestamp asc
  ```

- **Detect Policy Service circuit-breaker fallbacks**:
  ```sql
  fields @timestamp, service, correlationId, message
  | filter message like /DEGRADED_FALLBACK|Policy Service unavailable/
  | sort @timestamp desc
  ```

- **Recommended CloudWatch Alarms**:
  1. `InsureFlow/EC2 mem_used_percent > 85%` for 5 minutes.
  2. `InsureFlow/EC2 disk used_percent > 80%`.
  3. CloudWatch Metric Filter on `/insureflow/claims-service` matching `DEGRADED_FALLBACK` (`>= 5` occurrences in 5 minutes) to alert on Policy Service degradation.
