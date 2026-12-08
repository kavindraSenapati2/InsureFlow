# InsureFlow

InsureFlow is a microservices insurance policy and claims platform built with Java 17, Spring Boot 3, Apache Kafka (KRaft), MySQL, PostgreSQL, React (TypeScript + Vite), stateless JWT RBAC (`CUSTOMER`, `ADJUSTER`, `ADMIN`), Resilience4j, OpenTelemetry, Micrometer/Prometheus, JaCoCo, Docker Compose, and GitHub Actions.

## Architecture

```mermaid
flowchart LR
    UI["React UI + Nginx Proxy (:3000)"]

    subgraph CoreServices["Spring Boot 3 Microservices (JWT Validated in Every Service)"]
        PS["Policy Service (:8081)<br/>Auth, Policy CRUD, Premium Engine"]
        CS["Claims Service (:8082)<br/>Workflow State Machine, Resilience4j"]
        NS["Notification Service (:8083)<br/>Idempotent Consumer, Mock Email"]
    end

    MySQL[("MySQL 8 (:3306)<br/>insureflow_policy")]
    PGClaims[("PostgreSQL 16 (:5432)<br/>insureflow_claims")]
    PGNotif[("PostgreSQL 16 (:5432)<br/>insureflow_notifications")]
    Kafka["Apache Kafka KRaft (:9092)<br/>claims.created / claims.status-changed"]
    Jaeger["Jaeger OTLP (:4318 / :16686)<br/>& CloudWatch JSON Logs"]

    UI -->|"/api/auth, /api/policies"| PS
    UI -->|"/api/claims"| CS
    UI -->|"/api/notifications"| NS

    PS --> MySQL
    CS --> PGClaims
    NS --> PGNotif

    CS -->|"REST Verify (Timeout + Fallback)"| PS
    CS -->|"Publish Events (X-Correlation-Id)"| Kafka
    Kafka -->|"Consume & Deduplicate (eventId)"| NS

    PS -.->|"OTLP Traces + JSON Logs"| Jaeger
    CS -.->|"OTLP Traces + JSON Logs"| Jaeger
    NS -.->|"OTLP Traces + JSON Logs"| Jaeger
```

## Key Documentation

- **Architecture & Interview Trade-offs**: [docs/DECISIONS.md](docs/DECISIONS.md)
- **AWS EC2 & CloudWatch Deployment Guide**: [docs/AWS_EC2_CLOUDWATCH_DEPLOY.md](docs/AWS_EC2_CLOUDWATCH_DEPLOY.md)

## Repository Layout

- `common/`: Shared Maven module (`JwtService`, `JwtAuthenticationFilter`, `CorrelationIdFilter`, `ApiError`, Kafka event records, Logback JSON config).
- `policy-service/`: Auth (`/api/auth/**`), Policy CRUD, deterministic `PremiumCalculator`, policy verification endpoint (`/api/policies/{id}/verify`), MySQL + Flyway.
- `claims-service/`: Claim submission, workflow (`SUBMITTED -> UNDER_REVIEW -> APPROVED | REJECTED`), `PolicyVerificationClient` with timeouts + Resilience4j fallback, Kafka producer, PostgreSQL + Flyway.
- `notification-service/`: Idempotent Kafka consumer (`processed_events` + `notifications`), structured mock email sender, notification REST API, PostgreSQL + Flyway.
- `frontend/`: React 18 + TypeScript SPA (login/register, policy quotes & CRUD, claim filing & tracking, notification feed, adjuster review queue) + Nginx reverse proxy.
- `.github/workflows/ci.yml`: CI pipeline running backend Maven build/tests/JaCoCo, frontend tests/build, Compose validation, and Docker image builds.

## Setup & Running Locally

### 1. Environment Configuration

Copy `.env.example` to `.env` and set strong local credentials (never commit `.env`):

```bash
cp .env.example .env
```

Required variables include `JWT_SECRET` (minimum 32 bytes / 256 bits), `MYSQL_*`, `POSTGRES_*`, and `KAFKA_BOOTSTRAP_SERVERS`.

### 2. Run Full Stack with Docker Compose

```bash
docker compose up -d --build
```

- **Frontend UI**: `http://localhost:3000`
- **Jaeger Tracing UI**: `http://localhost:16686`
- **Service Health Endpoints**:
  - `http://localhost:8081/actuator/health` (`policy-service`)
  - `http://localhost:8082/actuator/health` (`claims-service`)
  - `http://localhost:8083/actuator/health` (`notification-service`)

Seeded local development demo credentials (when `insureflow.seed.enabled=true` and `users` table is empty):

| Role | Username | Password |
| :--- | :--- | :--- |
| `CUSTOMER` | `customer1` | `Customer@123` |
| `CUSTOMER` | `customer2` | `Customer@123` |
| `ADJUSTER` | `adjuster1` | `Adjuster@123` |
| `ADMIN` | `admin` | `Admin@123` |

### 3. Run Frontend Dev Server (Optional, without Docker for UI)

```bash
cd frontend
npm install
npm run dev
```

`frontend/vite.config.ts` proxies `/api/auth`, `/api/policies`, `/api/claims`, and `/api/notifications` to local services on ports `8081`, `8082`, and `8083`.

## API Reference

All endpoints accept and echo `X-Correlation-Id` and return standardized `ApiError` JSON payloads on errors. Except for `/api/auth/login`, `/api/auth/register`, and `/actuator/**`, every endpoint requires `Authorization: Bearer <JWT>`.

### Policy Service (`:8081`)

| Method | Path | Roles Allowed | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/login` | Public | Authenticate user and issue JWT |
| `POST` | `/api/auth/register` | Public | Register a new `CUSTOMER` account |
| `GET` | `/api/auth/me` | Authenticated | Return current JWT user summary |
| `POST` | `/api/policies/calculate-premium` | Authenticated | Calculate annual/monthly premium quote |
| `POST` | `/api/policies` | `CUSTOMER`, `ADMIN` | Issue a new insurance policy |
| `GET` | `/api/policies` | All roles | List own policies (`CUSTOMER`) or all (`ADJUSTER`/`ADMIN`) |
| `GET` | `/api/policies/{id}` | All roles | Get policy details (owner or staff) |
| `PUT` | `/api/policies/{id}` | Owner / `ADMIN` | Update policy terms and recalculate premium |
| `PATCH` | `/api/policies/{id}/cancel` | Owner / `ADMIN` | Cancel an active policy |
| `DELETE` | `/api/policies/{id}` | Owner / `ADMIN` | Cancel policy (`204 No Content`) |
| `GET` | `/api/policies/{id}/verify` | All roles | Verify active status, dates, ownership, and coverage cap |

### Claims Service (`:8082`)

| Method | Path | Roles Allowed | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/claims` | `CUSTOMER`, `ADMIN` | File a claim; verifies policy via REST with fallback; publishes `ClaimCreatedEvent` |
| `GET` | `/api/claims` | All roles | List claims (supports `?status=...`; customer-scoped vs full staff queue) |
| `GET` | `/api/claims/{id}` | All roles | Get claim details and status audit history |
| `PATCH` | `/api/claims/{id}/status` | `ADJUSTER`, `ADMIN` | Transition workflow status and publish `ClaimStatusChangedEvent` |

### Notification Service (`:8083`)

| Method | Path | Roles Allowed | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/notifications` | All roles | List notifications (customer-scoped vs staff view, optional `?claimId=...`) |
| `GET` | `/api/notifications/{id}` | All roles | Fetch single notification (owner or staff) |
| `PATCH` | `/api/notifications/{id}/read` | Owner / `ADMIN` | Mark notification as read |

### Observability Endpoints (All Services)

- `GET /actuator/health` (plus `/actuator/health/liveness`, `/actuator/health/readiness`)
- `GET /actuator/metrics`
- `GET /actuator/prometheus`

## How to Run Tests & Coverage

### Backend (JUnit 5 + Mockito + EmbeddedKafka + H2 + JaCoCo)

```bash
mvn -B clean verify
```

JaCoCo HTML and XML reports are written to:
- `common/target/site/jacoco/index.html`
- `policy-service/target/site/jacoco/index.html`
- `claims-service/target/site/jacoco/index.html`
- `notification-service/target/site/jacoco/index.html`

### Frontend (Vitest + React Testing Library + TypeScript Build)

```bash
cd frontend
npm test
npm run build
```

## Measured Test & Coverage Results

Every metric below was directly observed from running the commands in this repository.

### 1. Backend Build, Tests & JaCoCo Coverage

Command run:

```powershell
mvn -B -f c:\Users\Kavindra\Desktop\Apt\InsureFlow\pom.xml clean verify
```

Observed Reactor Summary:

```text
[INFO] Reactor Summary for InsureFlow Platform 1.0.0-SNAPSHOT:
[INFO] 
[INFO] InsureFlow Platform ................................ SUCCESS [  0.256 s]
[INFO] InsureFlow Common .................................. SUCCESS [  6.282 s]
[INFO] InsureFlow Policy Service .......................... SUCCESS [ 15.957 s]
[INFO] InsureFlow Claims Service .......................... SUCCESS [ 29.818 s]
[INFO] InsureFlow Notification Service .................... SUCCESS [ 18.822 s]
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] Total time:  01:11 min
```

Observed Test & JaCoCo XML Results (`target/site/jacoco/jacoco.xml`):

| Module | Tests Run (Failures / Errors / Skipped) | Instruction Coverage | Branch Coverage | Line Coverage | Class Coverage |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `common` | 9 (0 / 0 / 0) | 342/641 (53.35%) | 21/38 (55.26%) | 85/135 (62.96%) | 6/13 (46.15%) |
| `policy-service` | 11 (0 / 0 / 0) | 1753/2031 (86.31%) | 41/80 (51.25%) | 379/433 (87.53%) | 24/25 (96%) |
| `claims-service` | 6 (0 / 0 / 0) | 1204/1358 (88.66%) | 38/67 (56.72%) | 305/336 (90.77%) | 17/18 (94.44%) |
| `notification-service` | 3 (0 / 0 / 0) | 738/812 (90.89%) | 18/30 (60%) | 189/208 (90.87%) | 10/11 (90.91%) |

*(Note: Auto-configuration and security error-handler classes in `common` are tested via the Spring Boot integration suites of the three services rather than standalone `common` unit tests, which explains `common`'s standalone coverage percentage.)*

### 2. Frontend Tests & Production Bundle

Commands run in `frontend/`:

```powershell
npm.cmd test
npm.cmd run build
```

Observed output (`npm.cmd test`):

```text
 ✓ src/App.test.tsx (3 tests) 1384ms
   ✓ InsureFlow React UI > logs in as customer, previews premium, and hides adjuster queue 325ms
   ✓ InsureFlow React UI > files a claim and marks a notification as read on Claims & Alerts tab 887ms

 Test Files  1 passed (1)
      Tests  3 passed (3)
   Duration  2.83s (transform 106ms, setup 115ms, collect 271ms, tests 1.38s, environment 636ms, prepare 129ms)
```

Observed output (`npm.cmd run build`):

```text
vite v6.4.6 building for production...
transforming...
✓ 32 modules transformed.
rendering chunks...
computing gzip size...
dist/index.html                   0.43 kB │ gzip:  0.29 kB
dist/assets/index-IkdlK1d-.css    3.74 kB │ gzip:  1.30 kB
dist/assets/index-BwFj6lVd.js   161.81 kB │ gzip: 51.02 kB
✓ built in 392ms
```

### 3. Docker Compose Validation

Command run:

```powershell
docker compose config --quiet
```

Observed output: `docker compose config exit=0`.

## Known Limitations

- **Local Test Databases & Kafka**: Automated Maven tests run against H2 (`MODE=MySQL` / `MODE=PostgreSQL`) and `spring-kafka-test` `@EmbeddedKafka` rather than live MySQL 8, PostgreSQL 16, and KRaft Kafka containers, because no Docker daemon was active in the local build environment (Docker Compose config syntax was validated via `docker compose config --quiet`, and Docker image builds are wired in `.github/workflows/ci.yml`).
- **AWS EC2 & CloudWatch Guide**: The EC2 + CloudWatch deployment steps in [docs/AWS_EC2_CLOUDWATCH_DEPLOY.md](docs/AWS_EC2_CLOUDWATCH_DEPLOY.md) were authored and verified against Docker Compose / CloudWatch Agent configuration specifications, not executed against a live AWS account in this session.
- **Mock Email Delivery**: `NotificationService` persists notifications and logs a structured `MOCK_EMAIL_SENT` entry instead of integrating with AWS SES or an external SMTP relay.
- **Fallback Verification Reconciliation**: Claims accepted under `DEGRADED_FALLBACK` (`policyVerified=false`) are flagged for manual adjuster review and do not yet include a scheduled background job to re-verify against Policy Service once the circuit breaker closes.
- **Symmetric JWT Key & Demo Seed Data**: All three services verify HMAC-SHA256 JWTs using a shared `JWT_SECRET` rather than RS256/JWKS key rotation, and `SeedDataInitializer` inserts demo accounts on an empty database unless `insureflow.seed.enabled=false` is configured.
- **Transactional Outbox Not Implemented**: `ClaimService` publishes Kafka events directly after persisting to PostgreSQL rather than using a database outbox table + CDC relay, leaving a narrow failure window if the JVM crashes between DB commit and Kafka broker acknowledgment.
