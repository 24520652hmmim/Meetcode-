package com.meetcode.battle;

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
@SpringBootTest
@ActiveProfiles("test")
class BattlePipelineIT {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.7-alpine")
            .withInitScript("phase07-init.sql");
    @Container static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4.7-alpine").withExposedPorts(6379);
    private static final Path JWT_KEY = key();
    private final Problem problem = new Problem(UUID.randomUUID().toString(), 3, "Addition", "EASY", List.of("math"),
            List.of("PYTHON"), 1000, 256, "Add two numbers", "");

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

    @Test void simultaneousJoinsCannotOverfillAPrivateRoom() throws Exception {
        UUID owner = UUID.randomUUID();
        var room = battles.createRoom(owner, Language.PYTHON, problem);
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

    @Test void matchingReservationsAndFinalizationAreAtomic() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertThat(battles.enqueue(a, 1200, Language.PYTHON)).isEqualTo("QUEUED");
        assertThat(battles.enqueue(a, 1500, Language.JAVA)).isEqualTo("QUEUED");
        assertThat(battles.enqueue(b, 1220, Language.PYTHON)).isEqualTo("QUEUED");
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
        battles.releaseMatch(match.id());
        assertThat(battles.queueView(a).battleId()).isEqualTo(match.id());
        assertThat(battles.queueView(b).battleId()).isEqualTo(match.id());
        assertThat(store.players(match.id())).containsExactlyInAnyOrder(a,b);

        sql.update("UPDATE app.battles SET deadline=clock_timestamp()-interval '1 second' WHERE id=?", match.id());
        Instant t = store.now().minusSeconds(2);
        UUID winner = UUID.randomUUID();
        var earlier = new Job(winner, match.id(), a, problem.id(), 3, "ACCEPTED", t);
        var later = new Job(UUID.randomUUID(), match.id(), b, problem.id(), 3, "ACCEPTED", t.plusMillis(1));
        var snapshot = new Snapshot(true, List.of(later, earlier));
        try (var threads = Executors.newFixedThreadPool(2)) {
            var left = threads.submit(() -> battles.resolve(match.id(), snapshot));
            var right = threads.submit(() -> battles.resolve(match.id(), snapshot));
            left.get(10, TimeUnit.SECONDS);
            right.get(10, TimeUnit.SECONDS);
        }
        assertThat(battles.detail(a,match.id()).result().winnerSubmissionId()).isEqualTo(winner);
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
