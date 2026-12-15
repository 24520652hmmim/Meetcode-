# Phase 08 Battle realtime

Battle Service exposes native WebSocket with STOMP 1.2 at `/ws/battles`. Existing REST endpoints remain the entry points for matchmaking, rooms and submissions. The WebSocket carries start notifications and the caller's own submission status.

## Local setup

Complete the [Phase 07 setup](../phase-07/BATTLE_AND_MATCHMAKING.md) first. Update these service-local `.env` files.

| File | Values |
| --- | --- |
| `backend/api-gateway/.env` | `BATTLE_ROUTES_ENABLED=true`, `BATTLE_REALTIME_ROUTES_ENABLED=true` |
| `backend/battle-service/.env` | `BATTLE_ENABLED=true`, `BATTLE_REALTIME_ENABLED=true`, `BATTLE_WS_ALLOWED_ORIGINS=http://localhost:5173` |
| `backend/submission-service/.env` | `BATTLE_REALTIME_ENABLED=true` |

Set `BATTLE_WS_ALLOWED_ORIGINS` to the exact browser origin, including port. If using both `localhost` and `127.0.0.1`, list each exact origin, comma-separated. Keep Gateway `AUTH_ALLOWED_ORIGINS` consistent for browser requests that mint a ticket. Outside local and test profiles, use HTTPS origins and `wss://` on the public Gateway.

Run `./scripts/reprovision.sh` against the local infrastructure to install the status queue, bindings and Battle RabbitMQ permissions. Rebuild and restart Gateway, Battle and Submission using the [local instructions](../../README.md). Apply the new Submission Liquibase migration before enabling status events where runtime migrations are disabled. An Evaluation worker is required for real grading transitions.

## Client flow

1. Send `POST /api/v1/battles/websocket-ticket` with the user access JWT in `Authorization: Bearer …`. No body is required. Read `data.ticket` and `data.expiresAt`.
2. Open `ws://127.0.0.1:8080/ws/battles` with the two subprotocol offers `v12.stomp` and `meetcode-ticket.<ticket>`, in that order. Battle validates the ticket during its HTTP upgrade. Through Gateway, wait for STOMP `CONNECTED` before treating the connection as ready. The ticket is valid for at most 30 seconds and works once.
3. After `CONNECTED`, subscribe to the destinations below. Subscribe to the private start destination before joining matchmaking so the client can learn its battle ID. For a known battle, subscribe to the room topic as needed. The same start can arrive through both subscriptions; deduplicate by battle ID.
4. Continue creating rooms or entering matchmaking and submitting code over REST. Use the battle `deadline` to render the countdown. The server determines admission and the official result.
5. After reconnect, obtain a fresh ticket, re-subscribe, and refresh REST state with `GET /api/v1/matchmaking`, `GET /api/v1/battles/{id}` and `GET /api/v1/submissions/{id}` as applicable. Use terminal submission statuses as final and ignore backward transitions or repeated status messages.

Example using a native WebSocket as the transport for a STOMP 1.2 client.

```javascript
const socket = new WebSocket("ws://127.0.0.1:8080/ws/battles", [
  "v12.stomp",
  `meetcode-ticket.${ticket}`,
]);
```

| Destination | Authorization | Payload |
| --- | --- | --- |
| `/topic/battles/{battleId}` | PostgreSQL participant membership for that battle | `battle.started.v1` with battle ID, pinned problem ID/version, deadline and participant IDs |
| `/user/queue/battle.start` | Authenticated user's own sessions | The same start notification, useful before the battle ID is known |
| `/user/queue/battle.submission-status` | Authenticated submission owner only | `battle.submission.status.v1` with battle ID, submission ID and current status |

## Delivery and limits

Private room activation and automatic match creation emit a start notification after the database transaction commits. Submission Service records durable status hints with acceptance, queue confirmation, evaluation start and terminal evaluation. Battle consumes the hints, fetches the current canonical submission over its existing private API, validates participant ownership and forwards the source-free status. A delayed hint can therefore report a later canonical status.

Redis Pub/Sub fans notifications out to all Battle replicas. Each replica uses the in-process STOMP broker for its own sockets. WebSocket notifications are best-effort and have no history replay. The database and the REST snapshots remain authoritative. A durable RabbitMQ hint can be redelivered and the same status may arrive more than once.

Tickets are passed in the protocol header. Keep that header and ticket responses out of access or debug logs. Each user can have one outstanding ticket, and the session expires at the originating JWT's expiry. Socket caps are per Battle replica. The service allows 512 sockets total, four per user and 16 subscriptions per socket. It uses 10-second STOMP heartbeats, an 8 KiB inbound limit, and bounded outbound buffering. Client `SEND`, wildcard subscriptions and direct internal user queues are denied.

## Task index and verification

- [BE-105 Spring WebSocket Configuration](BE-105-spring-websocket-configuration.md)
- [BE-106 WebSocket Handshake Authentication](BE-106-websocket-handshake-authentication.md)
- [BE-107 STOMP Message Routing](BE-107-stomp-message-routing.md)
- [BE-108 Battle Room Subscription Authorization](BE-108-battle-room-subscription-authorization.md)
- [BE-109 Connection and Session Management](BE-109-connection-and-session-management.md)
- [BE-110 Battle Start Event](BE-110-battle-start-event.md)
- [BE-111 Submission Status Event](BE-111-submission-status-event.md)

Main sources compiled with Java 21 and Maven. Runtime handshake, RabbitMQ delivery, migrations and live reconnect remain pending verification. Tests were added and left unexecuted.
