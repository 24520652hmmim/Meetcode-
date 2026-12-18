# MeetCode architecture
Java 21, Maven reactor, six independent services and a reactive Spring Cloud Gateway. Host-run applications; Docker Compose hosts infrastructure. `common` is a plain Java technical contract library with no Spring or persistence dependencies. MVC adapters stay in each application so servlet dependencies never enter Gateway.

| Service | Port | Dependencies |
| --- | --- | --- |
| api-gateway | 8080 | None |
| user-service | 8081 | PostgreSQL meetcode_user |
| problem-service | 8082 | MongoDB meetcode_problem, Redis, MinIO |
| submission-service | 8083 | PostgreSQL meetcode_submission, RabbitMQ |
| evaluation-service | 8084 | RabbitMQ; management only |
| battle-service | 8085 | PostgreSQL meetcode_battle, Redis, RabbitMQ |
| recommendation-service | 8086 | PostgreSQL meetcode_recommendation, Redis, RabbitMQ |

Only five exact GET `/api/v1/system/<key>/ping` routes are registered in local/test. Paths are preserved. No business routes, worker consumers, queues, JWT, frontend, judge, matchmaking or AI provider calls exist.

Future route precedence (not active in Phase 01):

| Paths | Owner |
| --- | --- |
| /api/v1/users/me/submissions; /api/v1/problems/{id}/submissions; /api/v1/submissions/** | Submission |
| /api/v1/users/me/battles; /api/v1/battles/**; /api/v1/matchmaking/** | Battle |
| /api/v1/users/me/skills; /api/v1/users/me/recommendations and descendants | Recommendation |
| /api/v1/auth/**; /api/v1/users/me; /api/v1/users/{id}; /api/v1/users/{id}/rating-history; /api/v1/leaderboard | User |
| /api/v1/problems; /api/v1/problems/{id}; examples and test-cases children | Problem |
| /internal/**; downstream /actuator/**; downstream Swagger | Never proxy |

Specific collection children must precede broader user/problem rules when later phases activate those routes. Phase 01 cannot have these collisions because it uses exact diagnostic paths only. Gateway readiness does not depend on downstream availability. Evaluation has no route or public product API. Recommendation is included now solely as a skeleton with its own database.


Phase02/03/04 source additions: explicit opt-in User, Problem and Submission gateway policies now exist with role/ownership checks; prior future-route table remains the ownership map. Problem internal caller contracts are machine-only and not proxied. Submission stores snapshots, uses its own PostgreSQL outbox/inbox/quota and scoped Rabbit principal; future Evaluation remains a management skeleton, with test-only evaluator under Submission test sources. See latest phase reports for unverified acceptance state.
