# Phase 10 Gateway and security hardening

## Setup

Run `./scripts/init-battle-env.sh` to provision the distinct Battle-to-User rating credential alongside the existing Battle/Submission credentials. Keep plaintext with the caller and the hash with the receiver. Apply Battle Liquibase migration `004-outbox-correlation` before updating the Battle runtime. The local profile applies migrations at startup.

Set `GATEWAY_RATE_LIMIT_ENABLED=true` and `REDIS_HOST`, `REDIS_PORT` and `REDIS_PASSWORD` in `backend/api-gateway/.env` using the local infrastructure values. Set the allowed browser origins in `AUTH_ALLOWED_ORIGINS` on Gateway and User Service. Keep the existing service route flags for the APIs in use.

Outside local/test, expose Gateway to clients and bind downstream services to private interfaces with a network allowlist. The Problem, Submission, Battle and User machine routes require private TLS on the receiving request. Configure service DNS, private HTTPS endpoints and TLS trust before enabling the production paths. The HTTP clients decline redirects and do not use host proxy settings. Machine credentials are opaque scoped bearer credentials. The receiver and its exact method/path rules define the credential audience. There is no user impersonation or service JWT requirement in this design.

## Task coverage

| Task | Implementation |
| --- | --- |
| BE-128 Gateway routing | Existing method/path allowlists route each product endpoint to its owner. `/internal/**` stays outside all Gateway routes. The new rating lookup is direct between Battle and User. |
| BE-129 CORS | Exact origins and explicit methods. Credentialed CORS is limited to the four cookie auth mutations. Bearer API responses omit the credentials header. Browser auth mutations still check the origin on Gateway and User Service. |
| BE-130 JWT gateway filter | Gateway validates signature, issuer, audience and expiry through the shared verifier. Servlet services validate bearer JWTs independently. Incoming identity and forwarding headers are stripped. |
| BE-131 Distributed rate limiting | Atomic Redis counters per gateway login source IP, authenticated submission user and authenticated recommendation-refresh user. Defaults are 30, 20 and 6 requests per 60-second counter window. Limit responses use `429` and `Retry-After`. Redis outage returns `503` with `Retry-After` for those writes. Existing account limits and business quotas remain active. The login IP is the immediate peer, so a reverse proxy can share one bucket. |
| BE-132 Service authentication | Battle reads only the authenticated player's ID and rating through a User endpoint scoped to its machine credential. Problem and Submission retain separate per-caller credentials. Submission rejects credential reuse between Evaluation and Battle. |
| BE-133 Internal endpoint protection | Private TLS and exact authority rules gate artifact, execution data, admission and machine rating endpoints. No artifact or source data is added to Gateway routes. |
| BE-134 HTTP client timeout | The shared servlet transport bounds connection time, request time through the full response body and response byte count. Evaluation retains its existing per-call and enclosing evaluation deadlines. Gateway retains separate proxy connect and response timeouts. |
| BE-135 Retry and circuit breaker | The shared client retries selected safe GETs once on transient transport failures or `502/503/504` within the overall budget. The admission write, deadline snapshot seal, and Gemini POST are excluded. A per-client-instance circuit opens after five consecutive failures and admits one probe after 15 seconds. Existing service-safe errors and Gemini rule fallback are reused. |
| BE-136 Correlation ID | Gateway and servlet services normalize `X-Request-ID`. The shared client propagates it. Graded/status listeners carry RabbitMQ correlation into downstream HTTP. Battle persists correlation in its outbox, with event IDs backfilled for old rows. Submission and Evaluation retain the existing message correlation flow. |
| BE-137 Structured logging | Service console logs use ECS JSON. Gateway request records contain method, status, duration and request ID. Keep HTTP wire and body tracing disabled. Neither request headers nor payload data are fields in the new access record. |
| BE-138 Security integration tests | Gateway fixtures cover failed JWT validation, RBAC, internal path denial, CORS and correlation. Added User fixture checks machine-only rating access. Existing Submission integration covers cross-account denial. |

## Verification

Maven compiled the backend and test sources. Test execution, private TLS deployment, and live Redis quota behavior remain pending.
