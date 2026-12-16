# BE-127 Leaderboard rebuild

On startup with a missing Redis projection and every five minutes thereafter, the projector reads a repeatable PostgreSQL snapshot in UUID batches. It writes the results into a staging sorted set with a 15-minute TTL and then atomically renames it over the live key. The key names share a Redis Cluster hash slot. A marker keeps a valid empty leaderboard distinct from a missing key. The previous version remains readable while staging is in progress. Changes committed during rebuild stay in the pending table and are applied after promotion.

[AuthenticationIT](../../backend/user-service/src/test/java/com/meetcode/user/AuthenticationIT.java) covers the rating replay, delta and pending projection rows. Runtime Redis verification and test execution remain pending.
