# BE-122 Rating history

The [leaderboard migration](../../backend/user-service/src/main/resources/db/changelog/changes/004-leaderboard.sql) stores `delta` as a generated column computed from `new_rating - old_rating`. Existing rows gain the derived value automatically. The history API continues to return `battleId`, `oldRating` and `newRating`, and now includes `delta`. The battle rating transaction still commits both history rows together.
