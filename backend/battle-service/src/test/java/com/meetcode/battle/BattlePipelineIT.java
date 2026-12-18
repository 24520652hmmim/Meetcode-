package com.meetcode.battle;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.meetcode.battle.domain.Battles.*;
import com.meetcode.battle.exception.ApiException;
import com.meetcode.battle.matching.MatchQueue;
import com.meetcode.battle.repository.BattleStore;
import com.meetcode.battle.service.BattleService;
import com.meetcode.common.BattleContract.*;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;

@Testcontainers
@SpringBootTest(properties = {
        "meetcode.battle.enabled=false",
        "meetcode.battle.initial-range=50",
        "meetcode.battle.range-step=50",
        "meetcode.battle.expand-every-seconds=15",
        "meetcode.battle.max-range=500",
        "meetcode.battle.max-wait-seconds=300"
})
@ActiveProfiles("test")
class BattlePipelineIT {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.7-alpine")
            .withInitScript("phase07-init.sql");
    @Container static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4.7-alpine").withExposedPorts(6379);
    private static final Path JWT_KEY = key();
    private final Problem problem = new Problem(UUID.randomUUID().toString(), 3, "Addition", "EASY", List.of("math"),
            List.of("PYTHON", "JAVA"), 1000, 256, "Add two numbers", "");

    @DynamicPropertySource static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("BATTLE_DB_MIGRATOR_USER", POSTGRES::getUsername);
        registry.add("BATTLE_DB_MIGRATOR_PASSWORD", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
        registry.add("spring.rabbitmq.virtual-host", () -> "/");
        registry.add("spring.rabbitmq.username", () -> "fixture");
        registry.add("spring.rabbitmq.password", () -> "fixture");
        registry.add("meetcode.jwt.issuer", () -> "https://issuer.test");
        registry.add("meetcode.jwt.audience", () -> "meetcode-api");
        registry.add("meetcode.jwt.public-key-file", JWT_KEY::toString);
        registry.add("meetcode.jwt.key-id", () -> "fixture");
    }

    @Autowired BattleService battles;
    @Autowired BattleStore store;
    @Autowired MatchQueue queue;
    @Autowired JdbcTemplate sql;
    @Autowired StringRedisTemplate redis;
    @Autowired ObjectMapper mapper;

    @Test void cancellingMatchmakingRemovesTheWaitingEntryFromEveryIndex() {
        UUID user = UUID.randomUUID();
        String member = user.toString();
        String age = "{meetcode:battle}:age";
        String entries = "{meetcode:battle}:entries";
        String ratings = "{meetcode:battle}:rating";

        assertThat(battles.enqueue(user, 1200)).isEqualTo("QUEUED");
        assertThat(battles.queueView(user).state()).isEqualTo("QUEUED");
        assertThat(redis.opsForZSet().score(ratings, member)).isEqualTo(1200.0);
        assertThat(redis.opsForZSet().score(age, member)).isPositive();
        assertThat(redis.opsForHash().hasKey(entries, member)).isTrue();

        assertThat(battles.cancelQueue(user)).isEqualTo("IDLE");
        assertThat(battles.queueView(user).state()).isEqualTo("IDLE");
        assertThat(redis.opsForZSet().score(ratings, member)).isNull();
        assertThat(redis.opsForZSet().score(age, member)).isNull();
        assertThat(redis.opsForHash().hasKey(entries, member)).isFalse();

        assertThat(battles.enqueue(user, 1230)).isEqualTo("QUEUED");
        assertThat(redis.opsForZSet().score(ratings, member)).isEqualTo(1230.0);
        assertThat(battles.cancelQueue(user)).isEqualTo("IDLE");
    }

    @Test void legacyEntriesFromDifferentLanguageQueuesCanMatchByRating() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        queue.enqueue(first, 1200);
        queue.enqueue(second, 1220);
        var entries = redis.<String, String>opsForHash();
        String entriesKey = "{meetcode:battle}:entries";
        var python = mapper.readValue(entries.get(entriesKey, first.toString()), ObjectNode.class);
        var java = mapper.readValue(entries.get(entriesKey, second.toString()), ObjectNode.class);
        python.put("language", "PYTHON");
        java.put("language", "JAVA");
        entries.put(entriesKey, first.toString(), python.toString());
        entries.put(entriesKey, second.toString(), java.toString());
        var scores = redis.opsForZSet();
        scores.remove("{meetcode:battle}:rating", first.toString(), second.toString());
        scores.add("{meetcode:battle}:rating:PYTHON", first.toString(), 1200);
        scores.add("{meetcode:battle}:rating:JAVA", second.toString(), 1220);

        var match = queue.reserve();
        assertThat(match).isNotNull();
        assertThat(List.of(match.first().user(), match.second().user()))
                .containsExactlyInAnyOrder(first, second);
        assertThat(queue.reservation(match.id())).isEqualTo(match);
        assertThat(redis.hasKey("{meetcode:battle}:rating:PYTHON")).isFalse();
        assertThat(redis.hasKey("{meetcode:battle}:rating:JAVA")).isFalse();
        queue.release(match.id(), false, false);
    }

    @Test void ratingGapMustFitBothPlayersWindows() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        queue.enqueue(first, 1200);
        queue.enqueue(second, 1280);
        assertThat(queue.reserve()).isNull();

        increaseQueueAge(first, 20_000);
        assertThat(queue.reserve()).isNull();
        assertThat(queue.status(first)).isEqualTo("QUEUED");
        assertThat(queue.status(second)).isEqualTo("QUEUED");

        increaseQueueAge(second, 20_000);
        var match = queue.reserve();
        assertThat(match).isNotNull();
        assertThat(List.of(match.first().user(), match.second().user()))
                .containsExactlyInAnyOrder(first, second);
        queue.release(match.id(), false, false);
    }

    @Test void ratingWindowStaysCappedAndExpiredPlayersLeaveTheQueue() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        queue.enqueue(first, 1200);
        queue.enqueue(second, 1750);
        increaseQueueAge(first, 180_000);
        increaseQueueAge(second, 180_000);

        assertThat(queue.reserve()).isNull();
        assertThat(queue.status(first)).isEqualTo("QUEUED");
        assertThat(queue.status(second)).isEqualTo("QUEUED");

        increaseQueueAge(first, 130_000);
        assertThat(queue.reserve()).isNull();
        assertThat(queue.status(first)).isEqualTo("IDLE");
        assertThat(queue.status(second)).isEqualTo("QUEUED");
        queue.cancel(second);
    }

    private void increaseQueueAge(UUID user, long elapsedMillis) throws Exception {
        String member = user.toString();
        var entries = redis.<String, String>opsForHash();
        String entriesKey = "{meetcode:battle}:entries";
        var player = mapper.readValue(entries.get(entriesKey, member), MatchQueue.Player.class);
        var aged = new MatchQueue.Player(user, player.rating(), player.enqueuedAt() - elapsedMillis);
        entries.put(entriesKey, member, mapper.writeValueAsString(aged));
        redis.opsForZSet().add("{meetcode:battle}:age", member, aged.enqueuedAt());
    }

    @Test void simultaneousJoinsCannotOverfillAPrivateRoom() throws Exception {
        UUID owner = UUID.randomUUID();
        var room = battles.createRoom(owner, problem);
        var start = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var left = threads.submit(() -> join(room.invitation(), start));
            var right = threads.submit(() -> join(room.invitation(), start));
            start.countDown();
            assertThat(List.of(left.get(10, TimeUnit.SECONDS), right.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(battles.detail(owner, room.battle().id()).participantIds()).hasSize(2);
        assertThat(battles.detail(owner, room.battle().id()).state()).isEqualTo(State.ACTIVE);
        assertThatThrownBy(() -> battles.detail(UUID.randomUUID(), room.battle().id()))
                .isInstanceOf(ApiException.class);
    }

    @Test void persistedRoomExpiryIsClaimedAndFinalizedOnce() {
        UUID owner = UUID.randomUUID();
        var room = battles.createRoom(owner, problem);
        UUID id = room.battle().id();
        sql.update("UPDATE app.battles SET expires_at=created_at WHERE id=?", id);

        assertThat(store.due()).extracting(Battle::id).contains(id);
        assertThat(store.due()).extracting(Battle::id).doesNotContain(id);
        battles.resolve(id, null);
        battles.resolve(id, null);

        var expired = battles.detail(owner, id);
        assertThat(expired.state()).isEqualTo(State.CANCELLED);
        assertThat(expired.result().reason()).isEqualTo(Reason.ROOM_EXPIRED);
        assertThat(store.activeBattle(owner)).isEmpty();
        assertThat(sql.queryForObject("SELECT count(*) FROM app.battle_outbox WHERE battle_id=?", Integer.class, id))
                .isEqualTo(1);
    }

    @Test void admissionChecksThePinnedProblemAndClosesAtThePersistedDeadline() {
        UUID owner = UUID.randomUUID();
        UUID opponent = UUID.randomUUID();
        var room = battles.createRoom(owner, problem);
        UUID id = room.battle().id();
        var active = battles.join(opponent, room.invitation());

        var check = new Check(opponent, problem.id(), "PYTHON");
        var admission = battles.admission(id, check);
        assertThat(admission.problem()).isEqualTo(problem);
        assertThat(admission.deadline()).isEqualTo(active.deadline());
        assertThat(active.problem().languages()).containsExactly("PYTHON", "JAVA");
        assertThat(battles.admission(id, new Check(owner, problem.id(), "JAVA")).problem())
                .isEqualTo(admission.problem());
        assertThatThrownBy(() -> battles.admission(id, new Check(opponent, problem.id(), "CPP")))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.code()).isEqualTo("BATTLE_SUBMISSION_MISMATCH"));
        assertThatThrownBy(() -> battles.admission(id, new Check(UUID.randomUUID(), problem.id(), "PYTHON")))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.code()).isEqualTo("BATTLE_NOT_FOUND"));

        sql.update("UPDATE app.battles SET deadline=clock_timestamp() WHERE id=?", id);
        assertThatThrownBy(() -> battles.admission(id, check))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.code()).isEqualTo("BATTLE_NOT_ACTIVE"));
    }

    @Test void recoveringAnUncommittedReservationRestoresBothPlayersWithTheirOriginalWait() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        queue.enqueue(first, 1200);
        queue.enqueue(second, 1220);
        var lost = queue.reserve();
        assertThat(lost).isNotNull();
        assertThat(queue.status(first)).isEqualTo("RESERVED");
        assertThat(queue.status(second)).isEqualTo("RESERVED");

        // Make the lease due without waiting for the worker's 30-second recovery window.
        redis.opsForZSet().add("{meetcode:battle}:due", lost.id().toString(), 0);
        assertThat(queue.due()).contains(lost.id());
        battles.releaseMatch(lost.id());

        assertThat(queue.reservation(lost.id())).isNull();
        assertThat(queue.due()).doesNotContain(lost.id());
        assertThat(queue.status(first)).isEqualTo("QUEUED");
        assertThat(queue.status(second)).isEqualTo("QUEUED");
        battles.createMatch(lost, problem);
        assertThat(store.lookup(lost.id(), false)).isEmpty();

        var recovered = queue.reserve();
        assertThat(recovered).isNotNull();
        assertThat(recovered.id()).isNotEqualTo(lost.id());
        assertThat(List.of(recovered.first(), recovered.second()))
                .containsExactlyInAnyOrder(lost.first(), lost.second());
        queue.release(recovered.id(), false, false);
    }

    @Test void concurrentEnqueuesKeepOneEntryAndReservationBlocksRequeue() throws Exception {
        UUID user = UUID.randomUUID();
        String member = user.toString();
        String ratings = "{meetcode:battle}:rating";
        var start = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(() -> {
                start.await();
                return queue.enqueue(user, 1200);
            });
            var second = threads.submit(() -> {
                start.await();
                return queue.enqueue(user, 1240);
            });
            start.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo("QUEUED");
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo("QUEUED");
        }
        var scores = redis.opsForZSet();
        assertThat(scores.score(ratings, member)).isIn(1200.0, 1240.0);
        assertThat(scores.zCard(ratings)).isEqualTo(1L);

        UUID opponent = UUID.randomUUID();
        queue.enqueue(opponent, 1220);
        var match = queue.reserve();
        assertThat(match).isNotNull();
        assertThat(List.of(match.first().user(), match.second().user()))
                .containsExactlyInAnyOrder(user, opponent);
        assertThat(queue.enqueue(user, 1400)).isEqualTo("RESERVED");
        assertThat(scores.score("{meetcode:battle}:age", member)).isNull();
        assertThat(scores.score(ratings, member)).isNull();
        assertThat(queue.reserve()).isNull();
        queue.release(match.id(), false, false);
    }

    @Test void matchingReservationsAndFinalizationAreAtomic() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertThat(battles.enqueue(a, 1200)).isEqualTo("QUEUED");
        assertThat(battles.enqueue(a, 1500)).isEqualTo("QUEUED");
        assertThat(battles.enqueue(b, 1220)).isEqualTo("QUEUED");
        MatchQueue.Reservation match;
        try (var threads = Executors.newFixedThreadPool(2)) {
            var left = threads.submit(queue::reserve);
            var right = threads.submit(queue::reserve);
            var one = left.get(10, TimeUnit.SECONDS);
            var two = right.get(10, TimeUnit.SECONDS);
            assertThat(one == null ^ two == null).isTrue();
            match = one != null ? one : two;
        }
        battles.createMatch(match, problem);
        battles.createMatch(match, problem);
        battles.releaseMatch(match.id());
        assertThat(queue.reservation(match.id())).isNull();
        assertThat(queue.status(a)).isEqualTo("IDLE");
        assertThat(queue.status(b)).isEqualTo("IDLE");
        assertThat(battles.queueView(a).battleId()).isEqualTo(match.id());
        assertThat(battles.queueView(b).battleId()).isEqualTo(match.id());
        assertThat(store.players(match.id())).containsExactlyInAnyOrder(a,b);
        assertThatThrownBy(() -> battles.enqueue(a, 1200))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.code()).isEqualTo("BATTLE_ALREADY_ACTIVE"));

        Instant t = store.now().minusSeconds(2);
        var earlier = new Job(UUID.randomUUID(), match.id(), a, problem.id(), 3, "ACCEPTED", t, 100L, 2000L);
        var faster = new Job(UUID.randomUUID(), match.id(), b, problem.id(), 3, "ACCEPTED", t.plusMillis(1), 80L, 4000L);
        var snapshot = new Snapshot(true, List.of(earlier, faster));
        battles.resolve(match.id(), snapshot);
        assertThat(battles.detail(a, match.id()).state()).isEqualTo(State.ACTIVE);
        assertThat(battles.detail(a, match.id()).result()).isNull();

        sql.update("UPDATE app.battles SET deadline=clock_timestamp()-interval '1 second' WHERE id=?", match.id());
        var pending = new Job(faster.id(), match.id(), b, problem.id(), 3, "RUNNING", faster.submittedAt(), null, null);
        battles.resolve(match.id(), new Snapshot(true, List.of(earlier, pending)));
        assertThat(battles.detail(a, match.id()).result()).isNull();
        battles.graded(UUID.randomUUID(), "a".repeat(64), faster);
        battles.graded(UUID.randomUUID(), "b".repeat(64), earlier);
        assertThat(battles.detail(a, match.id()).result()).isNull();
        var start = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var left = threads.submit(() -> {
                start.await();
                battles.resolve(match.id(), snapshot);
                return null;
            });
            var right = threads.submit(() -> {
                start.await();
                battles.resolve(match.id(), snapshot);
                return null;
            });
            start.countDown();
            left.get(10, TimeUnit.SECONDS);
            right.get(10, TimeUnit.SECONDS);
        }
        assertThat(battles.detail(a,match.id()).result().winnerSubmissionId()).isEqualTo(faster.id());
        assertThat(sql.queryForObject("SELECT count(*) FROM app.battle_outbox WHERE battle_id=?", Integer.class, match.id()))
                .isEqualTo(1);
        assertThat(battles.queueView(a).state()).isEqualTo("IDLE");
    }

    private boolean join(String invitation, CountDownLatch gate) throws InterruptedException {
        gate.await();
        try {
            battles.join(UUID.randomUUID(), invitation);
            return true;
        } catch (ApiException conflict) {
            assertThat(conflict.status()).isEqualTo(409);
            return false;
        }
    }

    private static Path key() {
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            Path file = Files.createTempFile("meetcode-battle-it-", ".pem");
            var encoded = Base64.getMimeEncoder(64, new byte[]{10}).encodeToString(generator.generateKeyPair().getPublic().getEncoded());
            Files.writeString(file,"-----BEGIN PUBLIC KEY-----\n"+encoded+"\n-----END PUBLIC KEY-----\n");
            return file;
        } catch (Exception failure) {
            throw new IllegalStateException("Could not create fixture JWT key");
        }
    }

    @AfterAll static void cleanup() throws Exception { Files.deleteIfExists(JWT_KEY); }
}
