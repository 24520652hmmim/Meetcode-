# BE-101 Consume graded events

RabbitMQ binds the dedicated Battle queue `battle.graded.v1` to `submission.events` using routing key `submission.graded.v1`. Submission Service produces the canonical event after grading. Battle Service consumes the event when the Battle feature is enabled.

The listener checks RabbitMQ message properties, event identity and schema version. It fetches source-free canonical metadata from Submission Service at `GET /internal/v1/battle-submissions/{submission}` and compares the IDs, version and verdict. Solo submissions return `204` from the canonical endpoint and are acknowledged. For eligible battles, the service verifies membership, pinned problem/version and acceptance before the deadline, then saves the inbox record and submission ledger entry in one transaction. ACK follows the service transaction. An identical event ID and payload is a replay. A conflicting payload for the same event ID is rejected. Invalid events follow the dead-letter policy to `battle.graded.dlq.v1`.

The graded event updates the Battle ledger. After the deadline, reconciliation reads the sealed Submission snapshot for eligible jobs and canonical metrics, then applies the [winner rule](BE-102-winner-rule.md). The RabbitMQ event contract stays compatible.

- [RabbitMQ provisioning](../../infrastructure/rabbitmq/provision.sh#L85) defines the binding and dead-letter policy.
- [BattleGradedListener.java](../../backend/battle-service/src/main/java/com/meetcode/battle/messaging/BattleGradedListener.java) validates and acknowledges deliveries.
- [BattleGradedListenerTest.java](../../backend/battle-service/src/test/java/com/meetcode/battle/messaging/BattleGradedListenerTest.java) checks the service-before-ACK call order and rejection on canonical mismatch. [SubmissionPipelineIT.java](../../backend/submission-service/src/test/java/com/meetcode/submission/SubmissionPipelineIT.java) checks routing to the dedicated queue. Reviewed statically. Live RabbitMQ verification remains pending.
