# BE-121 Idempotent rating update

`app.processed_rating_battles` claims a battle ID in the same transaction as both rating and history changes. A replay with a new event ID and the same outcome is a no-op. A conflicting result is rejected. Rollback also removes the claim. History retains its unique user and battle pair constraint.

[AuthenticationIT](../../backend/user-service/src/test/java/com/meetcode/user/AuthenticationIT.java) contains a concurrent replay fixture that checks both ratings and the two history rows. Runtime verification and test execution remain pending.
