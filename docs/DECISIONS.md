# Architecture & Engineering Design Decisions

Each decision below is concise (2-3 sentences) to summarize trade-offs and alternatives for architecture reviews and technical interviews.

## 1. Database-per-Service Polyglot Persistence (MySQL + PostgreSQL)
Policy data uses MySQL 8 while Claims and Notification services use isolated PostgreSQL databases (`insureflow_claims` and `insureflow_notifications`), with Flyway managing schema migrations independently per service. Keeping separate databases avoids cross-service schema coupling and lets each service scale or evolve its data model without distributed locks. The trade-off is that cross-domain joins and two-phase commits are avoided in favor of API verification and asynchronous Kafka events.

## 2. Stateless HMAC-SHA256 JWT Validated in Every Service
Authentication endpoints live in `policy-service` to avoid maintaining a fourth microservice solely for login, while every service (`policy-service`, `claims-service`, `notification-service`) independently validates Bearer JWTs in `insureflow-common` using a shared secret (`JWT_SECRET`). Stateless verification removes synchronous auth-lookup latency and single-point-of-failure bottlenecks on every API call. For multi-team production scale, migrating from symmetric HS256 to asymmetric RS256/JWKS lets services verify signatures without sharing the signing key.

## 3. Distinguishing Business Rejections from Infrastructure Fallbacks in Policy Verification
When a customer files a claim, `claims-service` calls `policy-service` via `RestClient` with bounded connect/read timeouts wrapped in a Resilience4j `@CircuitBreaker`. Explicit `200 OK` rejections (`valid=false`, cancelled policy, or amount exceeding coverage) and `4xx` responses throw `PolicyVerificationRejectedException`, which is excluded from circuit-breaker failure counts and rejects the claim immediately. Downstream timeouts, connection failures, or `5xx` errors trigger a degraded fallback that records `policyVerified=false` and `DEGRADED_FALLBACK` so claims can still be captured for manual adjuster review rather than failing customer submissions during transient outages.

## 4. Explicit Claim Workflow State Machine
Claim statuses follow a strict directed workflow (`SUBMITTED -> UNDER_REVIEW -> APPROVED | REJECTED`) enforced in `ClaimStatus.canTransitionTo`, backed by an append-only `claim_status_history` audit table. Rejecting invalid jumps (such as `SUBMITTED -> APPROVED` or modifying terminal states) prevents race conditions and guarantees an auditable adjuster review step. Every valid transition emits a `ClaimStatusChangedEvent` keyed by `claimId` so Kafka preserves per-claim event ordering.

## 5. Idempotent Kafka Consumer via Persistent Event Deduplication
Kafka provides at-least-once delivery, so `notification-service` persists each consumed `eventId` in a `processed_events` table (with primary-key uniqueness and a `DataIntegrityViolationException` race guard) inside the same database transaction as the `notifications` insert. Duplicate deliveries or rebalances are safely ignored and tracked via the `insureflow.notifications.duplicates` Micrometer counter without sending repeat mock emails. This avoids heavyweight distributed transactions while guaranteeing at-most-once side effects per event ID.

## 6. Single-Node KRaft Kafka & Shared Common Module
Docker Compose runs Apache Kafka 3.8 in KRaft mode rather than Zookeeper to reduce container count, startup latency, and RAM footprint on single-host EC2 deployments. Shared security filters, correlation-ID MDC propagation, and Kafka event records live in the `insureflow-common` Maven module so serialization contracts and auth rules stay consistent across services without copy-paste drift. If services later split into separate repositories, `insureflow-common` can be published as a versioned Maven artifact.

## 7. Correlation ID Propagation & Structured JSON Logging
`CorrelationIdFilter` extracts or generates `X-Correlation-Id` at the edge of every HTTP request, binds it (alongside `userId`, `traceId`, and `spanId`) into SLF4J MDC, propagates it across REST calls and Kafka message headers, and logs structured JSON via Logstash Logback Encoder. Removing only custom MDC keys in `finally` preserves Micrometer OpenTelemetry trace context while preventing thread-local leaks across pooled servlet threads. This makes end-to-end request tracing straightforward in both Jaeger and AWS CloudWatch Logs Insights.
