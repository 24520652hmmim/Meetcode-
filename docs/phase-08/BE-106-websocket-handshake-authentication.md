# BE-106 WebSocket Handshake Authentication

An authenticated user uses the existing bearer JWT API to issue a WebSocket ticket. Redis stores a SHA-256 digest of a 32-byte random secret, scoped to that account and capped at 30 seconds or the remaining JWT life. Issuing another ticket replaces the previous outstanding ticket for the account. A Lua operation compares and deletes the matching secret atomically. Spring uses the redeemed identity as the socket principal. Wrong, expired and consumed tickets fail authentication. The browser passes the ticket in the secondary protocol offer and negotiates `v12.stomp`.

[BattleSocketTickets.java](../../backend/battle-service/src/main/java/com/meetcode/battle/realtime/BattleSocketTickets.java) implements issuance and redemption. [BattleSocketTicketsIT.java](../../backend/battle-service/src/test/java/com/meetcode/battle/realtime/BattleSocketTicketsIT.java) exercises concurrent redemption against isolated Redis. Test execution remains pending.
