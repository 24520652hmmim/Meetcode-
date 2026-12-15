# BE-093 Rating-based matching

Battle Service uses each player's server-read rating and Redis enqueue time to find a compatible opponent. The matching policy was introduced in commit `980f52c`.

## Matching policy

For each player, the rating window radius is `min(maxRange, initialRange + floor(wait / expandInterval) × rangeStep)`. A pair qualifies when both players are within the maximum wait and the rating difference fits both windows. For example, ratings 1200 and 1280 match once both players' windows reach 100 points under the defaults.

Each pass starts with the oldest waiting entries and queries candidates from the shared rating index. Among the candidates examined, the smallest rating difference wins. A tie goes to the earlier enqueue time, then the lexicographically lower user ID. The Lua pass examines at most 20 potential starters and up to 101 rating entries per starter so Redis work stays bounded. Expired entries are removed in batches of up to 100 per pass.

## Configuration

| Environment variable | Default | Behavior |
| --- | --- | --- |
| `BATTLE_INITIAL_RANGE` | 50 | Starting rating radius |
| `BATTLE_RANGE_STEP` | 50 | Rating points added at each interval |
| `BATTLE_EXPAND_EVERY_SECONDS` | 15 | Seconds between expansions |
| `BATTLE_MAX_RANGE` | 500 | Maximum effective rating radius |
| `BATTLE_MAX_WAIT_SECONDS` | 300 | Time before a waiting entry expires at the next matching pass |

[`BattleSettings`](../../backend/battle-service/src/main/java/com/meetcode/battle/config/BattleSettings.java) validates the configured values. [`MatchQueue.reserve()`](../../backend/battle-service/src/main/java/com/meetcode/battle/matching/MatchQueue.java) passes them to the [`reserve` operation in Lua](../../backend/battle-service/src/main/resources/redis/matchmaking.lua#L41), which calculates wait time using Redis `TIME`. [`BattleJobs.match()`](../../backend/battle-service/src/main/java/com/meetcode/battle/service/BattleJobs.java) requests matching when Battle is enabled.

## Verification

Two scenarios in [BattlePipelineIT.java](../../backend/battle-service/src/test/java/com/meetcode/battle/BattlePipelineIT.java) check that a pair qualifies only after both windows expand, and that the cap and wait expiry apply. The tests backdate the fixture's Redis metadata and age index so they can exercise the production Lua policy without sleeping. The scenarios were reviewed statically. Test execution and runtime acceptance remain pending.
