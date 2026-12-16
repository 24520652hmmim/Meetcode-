# BE-124 Global leaderboard API

`GET /api/v1/leaderboard?page=0&size=20` requires the existing user bearer JWT. It returns a `PageResponse` with rank, user ID, username, display name and rating. Page size is 1–100. Rank is one-based. Ties use UUID descending after rating descending, matching the reverse lexicographical order of Redis sorted-set members with equal scores. The API queries PostgreSQL if Redis is unavailable, uninitialized or any candidate on the cached page no longer matches the database.
