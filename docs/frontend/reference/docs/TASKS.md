# Frontend tasks — FULL_AI

All tasks are assigned to AI. Complete in dependency order; each task requires the listed acceptance evidence. Future-feature tasks are UI/demo-ready, not real backend completion.

| ID | Task | Acceptance criteria |
|---|---|---|
| FE-001 | Inspect repository and Phase 01–04 contracts | Record actual endpoints, DTOs, auth/CORS, available services and conflicts before editing. |
| FE-002 | Bootstrap React + TS + Vite | One frontend app; compatible dependencies pinned; dev and build run. |
| FE-003 | Ant Design + Tailwind theme | Shared purple/light theme; no reset conflicts; readable focus. |
| FE-004 | Routing and shared layout | Navigation, auth/admin guards, 404, responsive sidebar. |
| FE-005 | Axios and typed adapters | Gateway only; envelope/errors handled; demo isolated. |
| FE-006 | Authentication session | In-memory token, credentialed refresh, single flight, bootstrap, logout/cache cleanup. |
| FE-007 | Sign Up | Validates actual required fields and password bounds; 201 redirects to signin; no social login. |
| FE-008 | Sign In | Identifier/password; error and loading; redirect after success. |
| FE-009 | Home | Practice/battle links, available stats/history; unavailable stats not fabricated. |
| FE-010 | Problems list | Search prefix, skill/difficulty/language, zero-based backend paging, empty/error states. |
| FE-011 | Problem details | Public statement/examples/constraints; safe rendering and allowed languages. |
| FE-012 | Monaco workspace | Actual templates, reset confirm, preserve language drafts; no client evaluator. |
| FE-013 | Submit API | UUID key reused on safe retry, 64 KiB bound, 202 accepted, auth and quota errors. |
| FE-014 | Submission status | Bounded polling, terminal stop, optional own code, no hidden test artifacts. |
| FE-015 | Submission history | Own history, filters and paging, no N+1 per row. |
| FE-016 | Profile | GET/PATCH me, displayName only, rating history, no unauthorized mutation. |
| FE-017 | Admin problem editor | Role gate; actual draft create/update/archive/publish and revision conflict handling. |
| FE-018 | Admin test cases/skills | Bounded multipart, revision, taxonomy CRUD, no direct storage. |
| FE-019 | Battle lobby UI | Quick match and private room controls gated; demo badge on fixture data. |
| FE-020 | Matchmaking UI | Waiting, cancel, matched route; no fake real match. |
| FE-021 | Live battle workspace | Two players, timer, own editor only, reconnect state; future contract adapter. |
| FE-022 | Battle results/history | Win/loss/draw, official rating deltas when available; demo clearly marked. |
| FE-023 | Leaderboard | Responsive ranked table; no invented endpoint or real ranking. |
| FE-024 | AI practice | Candidate list, reasons, refresh and pending/fallback states; gated or demo. |
| FE-025 | Skill profile | Three tiers and unique solved counts; no artificial scores. |
| FE-026 | Loading/error/responsive QA | Mobile layouts, accessible focus, empty states, no secrets in build. |
| FE-027 | Automated tests | Unit/component and E2E; explicit mock vs live distinction. |
| FE-028 | Final integration and docs | Actual build/test report, setup README, feature availability matrix, remaining blockers. |
