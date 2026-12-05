# API conventions
Responses are explicit `ApiResponse<T>` records, never global response-body wrapping. JSON uses camelCase. Null data/error fields are omitted by Spring Jackson config; empty error details remain `[]`. `timestamp` is an ISO-8601 UTC Instant. `requestId` is a UUID, also returned in `X-Request-ID`. Incoming UUIDs use canonical 8-4-4-4-12 form; missing/invalid values are replaced. Gateway forwards that value and removes user identity headers. No identity or authentication is trusted or implemented.

Success: `{ "success": true, "data": { "service": "user-service", "status": "UP" }, "requestId": "<uuid>", "timestamp": "<UTC>" }`.
Error: `{ "success": false, "error": { "code": "NOT_FOUND", "message": "Not Found", "details": [] }, "requestId": "<uuid>", "timestamp": "<UTC>" }`.

Framework MVC errors use 400 VALIDATION_ERROR, 404 NOT_FOUND, 405 METHOD_NOT_ALLOWED; ApiException supports explicit safe codes/statuses such as 409 CONFLICT. Unexpected exceptions return 500 INTERNAL_ERROR without raw exception messages. Gateway errors use 502 UPSTREAM_ERROR, 503 UPSTREAM_UNAVAILABLE or 504 UPSTREAM_TIMEOUT; a connection failure defaults to 503. Security/rate limiting behaviors are deferred; future adapters must preserve status 401/403/429. Server logging includes only request ID/status/type, not request bodies or exception details. Use only public safe text when constructing ApiException.

PageResponse data is `{items,page,size,totalElements,totalPages,hasNext,hasPrevious}`. Zero-based page >= 0, size 1..100, totalElements >= 0. Empty results have totalPages=0. There is no product list endpoint yet; callers must map invalid bounds to 400 and allowlist sorting with a unique tie-breaker when domains arrive. Domain entities must not be serialized as API DTOs.

Actuator and OpenAPI retain native formats. No automatic wrapping for 204. Future 202 only acknowledges asynchronous acceptance. Diagnostics and docs exist only under local/test by default. There is no legacy API/frontend in this newly created project.
