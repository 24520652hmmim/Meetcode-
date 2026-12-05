# MeetCode Phase 02 API
All JSON uses the common ApiResponse and request ID. No entities or credential hashes are serialized. Unknown JSON fields are rejected.

| Method | Path | Authorization | Result |
|---|---|---|---|
| POST | /api/v1/auth/register | Trusted Origin, JSON | 201 public profile; no login |
| POST | /api/v1/auth/login | Trusted Origin, JSON | 200 access JWT + HttpOnly refresh cookie |
| POST | /api/v1/auth/refresh | Trusted Origin + cookie; no body | 200 rotated access JWT + cookie |
| POST | /api/v1/auth/logout | Trusted Origin + optional cookie; no body | 204; matching cookie cleared |
| GET/PATCH | /api/v1/users/me | USER or ADMIN JWT | Own profile; PATCH only displayName |
| GET | /api/v1/users/{uuid} | USER or ADMIN JWT | Active public-facing profile |
| GET | /api/v1/users/{uuid}/rating-history | USER or ADMIN JWT | Zero-based page, size 1..100; createdAt DESC, id DESC |

Registration: username, email, password, displayName only. Username/email normalized to lowercase Locale.ROOT and trimmed; username ASCII [a-z0-9_]{3,32}. Password is never trimmed: minimum 12 Unicode code points and maximum 72 UTF-8 bytes. Display name is trimmed, 1..80 code points. Default rating 1200, role USER; no default admin or synthetic rating history. Duplicate canonical identities return generic 409 USER_ALREADY_EXISTS. Profile role/rating/email/status/id/password injection returns 400.

Login: identifier and password. Response data has accessToken, tokenType=Bearer, expiresIn, and user {id, username, displayName, rating}. Refresh secret is cookie-only. Login/register/refresh/logout responses use no-store. Refresh/logout ignore an expired/invalid access header and authenticate only the refresh cookie plus Origin policy. Invalid login: INVALID_CREDENTIALS. Invalid refresh: INVALID_REFRESH_TOKEN and cookie cleared. Security: UNAUTHENTICATED or ACCESS_DENIED (legacy Phase 01 framework FORBIDDEN remains a framework mapping). Rate limit: 429 RATE_LIMITED + Retry-After. Optimistic/locking conflicts: 409 CONFLICT.

Frontend integration is deferred: keep access JWT in memory, send Authorization: Bearer for profiles, use credentials:include for auth, supply the configured frontend Origin, and single-flight refresh. Never put refresh tokens in localStorage or JS-readable storage. No frontend files were changed. Gateway preserves Set-Cookie and current User-specific routes only; later service paths remain reserved.
