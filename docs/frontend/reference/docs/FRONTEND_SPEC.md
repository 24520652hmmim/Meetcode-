# MeetCode — Frontend MVP implementation specification

Execution mode: FULL_AI. Implement the frontend only. This is a backend-focused portfolio project, not a commercial design system. Keep the UI simple and consistent. The supplied backend specifications are design contracts, not proof that the running services implement them. Inspect the actual repository, gateway routes, DTOs, OpenAPI and runtime configuration before coding. Document any differences; do not silently modify backend contracts or invent working endpoints.

## 1. Technology and boundaries

- ReactJS + TypeScript + Vite; Ant Design and @ant-design/icons; Tailwind CSS for layout, spacing and responsive utilities. Use compatible stable releases and commit the lockfile. Keep existing compatible frontend versions if a frontend exists. Configure Tailwind for its installed major; avoid reset conflicts with Ant Design; use one ConfigProvider and one Ant Design App provider.
- React Router, Axios, Monaco Editor (`@monaco-editor/react`); TanStack Query optional (recommended for server state). Use Context for auth, simple component state elsewhere. No Redux, Next.js, micro-frontends, chat, social login, tournaments, email verification, forgot/reset password, payment, fancy animations or additional services. No custom design-system library.
- One frontend folder, one SPA. API base `/api/v1` via API Gateway, preferably same-origin reverse proxy. Vite dev proxy targets configured gateway (default localhost:8080); dev port 5173. Never expose internal services, MinIO, RabbitMQ, credentials, or LLM keys. `.env.example` includes VITE_API_BASE_URL and feature switches only; no secret in VITE variables.
- Desktop first: 1440x900 reference, usable at 1280px, responsive down to 360px. On mobile, sidebar becomes Drawer, tables scroll, editor/problem panes stack or switch via tabs. Keyboard accessible controls, visible focus, labels, sensible heading hierarchy, and status text (not color alone).

## 2. Visual design

Use white surfaces, light gray (#F7F8FC) page, dark text (#172033), secondary text (#667085), border (#E5E7EB), primary purple (#635BEB), primary hover (#5148D8). Easy/accepted green, medium/pending amber, hard/errors red. Inter or system sans; code monospace. Cards 8–12px radius; thin borders, minimal shadows. Header 64px, sidebar 220px, content padding 24px, spacing multiples of 8. Main nav: Home, Problems, Battle, AI Practice, Leaderboard, Submissions, Profile. Admin visible only to ADMIN. A simple profile menu with profile/logout; no notification feature unless implemented. Auth pages have centered card with logo and no application sidebar. One workspace shell for problem and battle with full-height split layout; opponent source code NEVER visible. Default English UI consistently, even where some supplied visual references use Vietnamese. All reference metrics/usernames are illustrative, not real achievements.

## 3. Routes and screen behavior

| Screen | Route | Main components and behavior | Availability |
|---|---|---|---|
| Sign Up | /signup | Username, email, display name, password, confirm password; submit then sign-in | Phase 02 |
| Sign In | /signin | Username identifier, password; authenticate and return to intended route | Phase 02 |
| Home | / | Welcome, two actions, recent submissions, simple stats when available | 02–04 partial |
| Problems | /problems | Search, difficulty/skill/language filter, paginated table | Phase 03 |
| Problem workspace | /problems/:problemId | Statement/examples/constraints, language, editor, submit/result | 03–05 |
| Submission result | /submissions/:submissionId | State, aggregate counts, runtime/memory if returned, own code optional | 04–05 |
| Submission history | /submissions | Own history, filters, pagination | Phase 04 |
| Battle lobby | /battle | Elo, quick match, private room if supported, recent battles | Phase 07 |
| Matchmaking | /battle/matchmaking | Searching state, elapsed time, cancel; match-found transition | 07–08 |
| Live Battle | /battle/:battleId | Players, rating, authoritative countdown, same problem, own editor, opponent status | 07–08 |
| Battle result | /battle/:battleId/result | Win/loss/draw, player summary, Elo delta when confirmed | 07–09 |
| Leaderboard | /leaderboard | Rank, username, rating, optional wins/win rate when available | Phase 09 |
| AI Practice | /recommendations | Skill weaknesses, recommended problems with reasons, refresh | Phase 13 |
| Profile / Skills | /profile | Own profile, editable display name, skill tags grouped by tier, rating history | 02 + 13 |
| Admin | /admin/problems | Draft CRUD, version-aware publish, test case files, skill tags | Phase 03 |

Use a 404 page and route-level error boundary. Problems and auth pages are public. Other user-specific routes require login; Home can show a guest view. Admin route has role gate for UX only; backend is authoritative. Do not store role flags as authority. Avoid routes that conflict with API paths in deployment.

## 4. Integration rules and API contract

Use existing Phase 01 response envelope. Inspect actual response DTOs; common pattern `{success,data,requestId,timestamp}`. Axios response adapters unwrap it consistently; normalize errors using actual error DTO. Handle 400 field errors, 401 session expiry, 403 denial, 404 not found, 409 conflict, 413 size, 422 validation, 429 Retry-After, 503 unavailable. No raw stack traces. No logging passwords, tokens, submitted code, or hidden test data. Cancel obsolete GETs on navigation; avoid auto-retrying mutations except explicitly idempotent cases. Loading skeleton/spinner, empty state, error and retry on every server-driven page. Never replace failed real calls with successful fake results.

### Auth — Phase 02

- POST `/auth/register` with `{username,email,password,displayName}`; confirmation is FE only. Registration returns 201, redirect to `/signin`. No email sending/verification or Gmail sign-in. Note: email is required by the existing spec, not necessarily Gmail; removing email entirely requires a separately approved backend change. Minimum password length 12 characters, max 72 UTF-8 bytes per Phase 02; use actual constraints for other fields. Do not trim password. Validate with Ant Form; disable pending submits; show safe errors.
- POST `/auth/login` with `{identifier,password}`. Response `data.accessToken`, `expiresIn`, `user`; refresh token is HttpOnly cookie, not JSON. Bearer access token held in memory only. Axios with credentials for browser auth endpoints; use permitted Origin / same-origin proxy. Do not use localStorage/sessionStorage for tokens, or read refresh cookie via JS.
- POST `/auth/refresh` (no body token) rotates cookie, returns new access token. Single-flight refresh per tab, one retry for eligible 401 requests only; do not intercept auth endpoint failures recursively. Coordinate across tabs where possible (Web Locks + BroadcastChannel or documented alternative) to avoid refresh reuse/family revocation. On failure clear user/session and redirect; initial reload runs session bootstrap before protected-route redirect. Never replay non-idempotent mutations blindly; submission uses stable idempotency key.
- POST `/auth/logout` (204, no token body); clear in-memory state and cached private queries, cancel pending refresh, route to signin. Do not falsely report server logout if network fails; offer retry. GET `/users/me`; PATCH `/users/me` with `{displayName}` only; GET `/users/{userId}/rating-history?page=0&size=20`. No arbitrary rating edit.

### Problems — Phase 03

- GET `/problems?q=&difficulty=&skillId=&language=&page=0&size=20&sort=publishedAt,desc` (repeat skillId, ANY semantics). q is normalized title prefix, not arbitrary full-text search. Debounce 300 ms, reset page on filters. Ant Table pagination is one-based; convert to API zero-based. GET `/skills` for active skills. Do not include status filter/acceptance column unless supported; user-specific solved statuses only when actual data is available (never infer from a partial history page). No user-visible Create Problem button except ADMIN.
- GET `/problems/{problemId}`, `/problems/{problemId}/examples`, `/problems/{problemId}/templates/{language}`. Read allowed languages, version, statement, constraints, public examples, time/memory limits. Use backend template exactly; execution contract is stdin/stdout, not LeetCode method-only unless actual backend supports wrapper. Render statement as sanitized Markdown or plain text; no unsafe HTML. Preserve drafts per user/problem/version/language in memory; optional local draft persistence only for source code with clear opt-in and scoped cleanup, never tokens.
- Monaco editor dark theme within light shell; select PYTHON/CPP/JAVA only when allowed. Reset template with confirmation. Submit button only if authenticated and evaluation available or explicitly queued-only local demo. Do not implement browser evaluation or expose hidden test cases. Run button is optional, disabled/hidden until actual public-test execution endpoint exists. Show static public examples instead.

### Submission — Phase 04

- POST `/submissions` body `{problemId,language,sourceCode}`, `Idempotency-Key` UUID per intentional submission. Preserve key/body across network retry; new explicit attempt gets new key. Source max 64 KiB UTF-8 and nonblank. No userId, version, status, skills or attemptId sent. Do not send battleId before Phase 07 enables it.
- 202 means durable acceptance, not AC. Use returned submissionId and navigate to result or inline status. GET `/submissions/{submissionId}` poll every ~2 s while nonterminal, with bounded backoff and pause on hidden tab; stop on terminal, unmount/logout or timeout. Show "Still waiting" and manual refresh instead of fake failure; phase 05 must be running for real verdict. Optional `includeSource=true` for own code only. Never show hidden test inputs/expected output/IDs, internal logs or attempt metadata. Aggregate counts only when returned.
- States PENDING, QUEUED, RUNNING, ACCEPTED, WRONG_ANSWER, TIME_LIMIT_EXCEEDED, MEMORY_LIMIT_EXCEEDED, COMPILATION_ERROR, RUNTIME_ERROR, SYSTEM_ERROR. Unknown status displayed neutrally, never as accepted. Metrics optional; use em dash if absent. No fabricated score.
- GET `/users/me/submissions?page=0&size=20` with supported problemId/language/status filters; GET `/problems/{problemId}/submissions` for own problem history. Use pinned problem data if provided; no per-row request fan-out. Old archived problem history remains accessible.

### Battle, leaderboard — future contracts

No verified Phase 07–09 REST/WS contract is included. Define TypeScript interfaces/adapters for future use, do not hardcode guessed endpoints or publish fake successful matches in real mode. Explicit demo mode uses separate fixtures and a visible DEMO badge. Real mode feature gate hides actions or displays "Coming soon" until backend routes and authentication are inspected. Quick match, cancel, private-room join, active match and reconnect use authoritative server state when implemented. Countdown based on server endsAt; local countdown is display only; server decides deadline/winner. Opponent display name/rating/status only; no opponent source or hidden verdict details. On reconnect re-fetch snapshot, reconcile versions/events, ignore stale updates; no client Elo calculation as authority. Use actual Spring WebSocket/STOMP contract once available; unsubscribe on unmount and reconnect only with valid auth. No tournaments/chat. Battle result shows official verdict and rating change only if returned. Leaderboard pagination, rank and Elo from server, not sorted from a single partial page.

### Recommendations — proposed Phase 13

GET `/users/me/skills`; group FUNDAMENTAL/INTERMEDIATE/ADVANCED by returned taxonomy; distinguish unique solved count and mastery if returned. No invented mastery percentages. GET `/users/me/recommendations?limit=10`; POST `/users/me/recommendations/refresh` returns 202 runId; GET `/users/me/recommendations/runs/{runId}` until READY/FAILED/STALE then reload snapshot. Display recommendation reason, difficulty, tags and generatedAt/source when available; render explanations as plain text. Preserve stale recommendations on refresh errors, show source/fallback when provided. GET never triggers client-side LLM calls. Feedback optional if backend supports actual contract. Until Phase 13 implemented, use demo only or coming soon. Never expose LLM credentials or send raw code to external AI from FE.

### Admin — Phase 03

Admin-only simple table and modal/drawer. GET `/admin/problems`, `/admin/problems/{problemId}`; POST `/problems`, PATCH/DELETE `/problems/{problemId}`, POST `/problems/{problemId}/publish`. Mutation precondition `If-Match` from draftRevision per actual API, reload on 409/428 and preserve local unsaved values. Form fields slug/title/statement/constraints/difficulty/skillIds/languages/templates/timeLimitMs/memoryLimitMb/comparisonMode. Test upload POST `/problems/{problemId}/test-cases` multipart visibility, inputFile, expectedOutputFile, optional public explanation. Use expected revision; delete attachment with `/problems/{problemId}/test-cases/{testCaseId}`. No direct MinIO requests or keys. Skill management GET/POST `/admin/skills`, PATCH/DELETE `/admin/skills/{skillId}`; use actual DTO. Never display admin controls to normal users or assume client gating is security.

## 5. Suggested folder structure

```
frontend/
  src/
    app/          # router, providers, theme
    components/   # AppLayout, PageHeader, StatusTag, EmptyState, CodeEditor
    features/
      auth/       # pages, context, API and types
      problems/
      submissions/
      battle/
      recommendations/
      leaderboard/
      profile/
      admin/
    lib/          # axios, errors, env, query client
    mocks/        # explicit demo only
    styles/
    main.tsx
  tests/
  .env.example
  README.md
```

Avoid unnecessary layers and duplicate shared DTOs. Feature-specific typed adapters own API serialization. All services accessed through gateway. Preserve any existing frontend; adapt or migrate explicitly rather than delete unrelated files.

## 6. Implementation order and verification

Read TASKS.md. Implement all tasks without asking confirmation after each. Real integration first for Phase 02–04; future views are demo/gated, not claims of implemented backend. Use Vitest + React Testing Library for form, auth, statuses and polling; Playwright (or existing E2E) for register/login, filters, submit 202 → pending → terminal with controlled mock, admin permission UX and demo battle. Separate mock tests from live gateway smoke tests. Run install, typecheck, lint, test, build and relevant E2E; report actual commands/output and failures. Ensure app runs via `npm run dev`, `npm run build`, `npm run preview`. Pin dependencies in lockfile; verify build. No made-up metrics. Deliver runnable source and report with changes, route availability and backend blockers.
