# MeetCode frontend design & implementation pack

This pack is a design and implementation handoff for Cursor, not the finished React source code. All tasks are FULL_AI. Copy the pack into your repository (e.g. `docs/frontend/`) and adjust the prompt file paths accordingly.

1. Read `docs/FRONTEND_SPEC.md` (authoritative MVP behavior).
2. Use `docs/TASKS.md` (28 tasks) and `docs/CURSOR_PROMPT.md`.
3. Open `prototype/index.html` locally in a browser: interactive navigation across 15 standalone full-page layouts, illustrative data only. This is HTML/CSS design reference, not production FE.
4. `ui-references/` contains six original full-size generated images from the conversation, not cropped panels. The remaining screens are represented by separate full-page HTML views, not newly generated PNGs. Visual references contain some placeholder controls/metrics and mixed labels; follow the spec rather than copying unsupported features.
5. `backend-contracts/` includes earlier Phase 01–04 and initial recommendation specs. Some older filenames/branding say Zeetcode; MeetCode is the intended name. These are specifications, not verified live source.

Authentication: username/password sign-in, no Gmail/Google login, no email confirmation/reset. Registration still collects an ordinary email and display name because the Phase 02 backend contract requires them. Changing that contract needs explicit approval. Battle/AI/leaderboard UI must be demo/gated until their backend is available. No hidden test data or opponent source in UI.
