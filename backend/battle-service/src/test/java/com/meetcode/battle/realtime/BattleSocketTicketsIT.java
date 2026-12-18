package com.meetcode.battle.realtime;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class BattleSocketTicketsIT {
    @Container static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4.7-alpine").withExposedPorts(6379);

    @Test void aTicketAuthenticatesOnlyOneOfTwoSimultaneousHandshakes() throws Exception {
        Instant now = Instant.parse("2026-12-15T01:00:00Z");
        UUID user = UUID.randomUUID();
        var jwt = Jwt.withTokenValue("fixture-token").header("alg", "RS256").subject(user.toString())
                .issuedAt(now).expiresAt(now.plusSeconds(90)).build();
        var factory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        factory.afterPropertiesSet();
        try {
            var tickets = new BattleSocketTickets(new StringRedisTemplate(factory), Clock.fixed(now, ZoneOffset.UTC));
            var issued = tickets.ticket(jwt, new MockHttpServletRequest()).getBody().data();
            assertThat(issued.expiresAt()).isEqualTo(now.plusSeconds(30));
            var start = new CountDownLatch(1);
            try (var workers = Executors.newFixedThreadPool(2)) {
                var first = workers.submit(() -> { start.await(); return tickets.redeem(issued.ticket()); });
                var second = workers.submit(() -> { start.await(); return tickets.redeem(issued.ticket()); });
                start.countDown();
                var one = first.get(10, TimeUnit.SECONDS);
                var two = second.get(10, TimeUnit.SECONDS);
                assertThat((one == null) ^ (two == null)).isTrue();
                assertThat(one != null ? one : two).isEqualTo(new BattleSocketTickets.Player(user, now.plusSeconds(90)));
            }
            assertThat(tickets.redeem(issued.ticket())).isNull();
        } finally {
            factory.destroy();
        }
    }
}
