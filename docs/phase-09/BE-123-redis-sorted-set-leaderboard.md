# BE-123 Redis sorted-set leaderboard

[BattleRatingService](../../backend/user-service/src/main/java/com/meetcode/user/service/BattleRatingService.java) upserts one pending projection revision per user inside the transaction that writes the Elo result. [LeaderboardProjector](../../backend/user-service/src/main/java/com/meetcode/user/service/LeaderboardProjector.java) polls every two seconds for committed revisions and projects the latest database rating. Redis stores one member per user, scored by rating. A user becomes eligible after their first rated battle while their account is active.

Set `USER_LEADERBOARD_ENABLED=true` and the shared Redis settings in `backend/user-service/.env`. Apply the User Liquibase migration and restart User Service. Gateway uses the existing `AUTH_USER_ROUTES_ENABLED` switch. PostgreSQL seeds the first projection from existing history.
