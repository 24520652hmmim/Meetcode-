package com.meetcode.recommendation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.recommendation.domain.Recommendations.*;
import com.meetcode.recommendation.service.CandidateClient;
import com.meetcode.recommendation.service.GeminiProvider;
import com.meetcode.recommendation.service.RecommendationProvider;
import com.meetcode.recommendation.service.RecommendationWorker;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@AutoConfigureMockMvc
@ActiveProfiles("test")
@SpringBootTest(properties = {"meetcode.recommendation.enabled=true", "meetcode.recommendation.gemini-enabled=true",
        "meetcode.recommendation.gemini-api-key=synthetic", "meetcode.recommendation.problem-token=" +
        "synthetic-machine-token-for-isolated-test-suite-without-network", "RECOMMENDATION_CONSUMER_ENABLED=false",
        "RECOMMENDATION_WORKER_INITIAL_DELAY_MS=86400000"})
class RecommendationFlowIT {
    private static final String QUEUE = "recommendation.graded.v1";
    private static final String KEY = "submission.graded.v1";
    private static final String API = "/api/v1/users/me";
    private static final Path PUBLIC_KEY = key();
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.7-alpine")
            .withInitScript("recommendation-init.sql");
    @Container static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1.6-management-alpine");
    @Container static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4.7-alpine").withExposedPorts(6379);

    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.liquibase.user", POSTGRES::getUsername);
        registry.add("spring.liquibase.password", POSTGRES::getPassword);
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
        registry.add("spring.rabbitmq.virtual-host", () -> "/");
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
        registry.add("meetcode.jwt.public-key-file", PUBLIC_KEY::toString);
        registry.add("meetcode.jwt.issuer", () -> "https://issuer.test");
        registry.add("meetcode.jwt.audience", () -> "meetcode-api");
        registry.add("meetcode.jwt.key-id", () -> "fixture");
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate sql;
    @Autowired RabbitListenerEndpointRegistry listeners;
    @Autowired RecommendationWorker worker;
    @MockitoBean CandidateClient catalog;
    @MockitoBean GeminiProvider gemini;

    @Test void canonicalReplayRefreshIsolationAndProviderFailure() throws Exception {
        UUID user = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        UUID solved = UUID.randomUUID();
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var available = List.of(candidate(solved, now), candidate(UUID.randomUUID(), now), candidate(UUID.randomUUID(), now));
        var present = new AtomicReference<>(available);
        when(catalog.taxonomy()).thenReturn(List.of(new Tag("array", "Arrays", Tier.FUNDAMENTAL, true)));
        when(catalog.candidates(anyList(), anyList())).thenReturn(new Pool(available, "fixture-version"));
        when(catalog.revalidate(anyList())).thenAnswer(invocation -> {
            List<UUID> ids = invocation.getArgument(0);
            return present.get().stream().filter(candidate -> ids.contains(candidate.problemId())).toList();
        });
        when(gemini.rank(any())).thenThrow(new RecommendationProvider.Unavailable());

        var factory = new com.rabbitmq.client.ConnectionFactory();
        factory.setHost(RABBIT.getHost());
        factory.setPort(RABBIT.getAmqpPort());
        factory.setUsername(RABBIT.getAdminUsername());
        factory.setPassword(RABBIT.getAdminPassword());
        try (var connection = factory.newConnection(); var channel = connection.createChannel()) {
            channel.exchangeDeclare("submission.events", "topic", true);
            channel.queueDeclare(QUEUE, true, false, false, null);
            channel.queueBind(QUEUE, "submission.events", KEY);
            listeners.getListenerContainer("recommendation-graded").start();
            var earlier = grade(user, solved, now.minusSeconds(45), now.minusSeconds(25));
            send(channel, grade(user, solved, now.minusSeconds(30), now.minusSeconds(10)));
            send(channel, earlier);
            send(channel, earlier);
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                assertThat(sql.queryForObject("SELECT count(*) FROM app.graded_submission_inbox WHERE user_id=?", Long.class, user)).isEqualTo(2L);
                assertThat(sql.queryForObject("SELECT first_accepted_at FROM app.user_problem_progress WHERE user_id=? AND problem_id=?",
                        java.sql.Timestamp.class, user, solved).toInstant()).isEqualTo(earlier.submittedAt());
            });
        } finally { listeners.getListenerContainer("recommendation-graded").stop(); }

        mvc.perform(get(API + "/skills").with(identity(user))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[0].skills[0].solvedCount").value(1))
                .andExpect(jsonPath("$.data.groups[0].skills[0].attempts").value(2));
        mvc.perform(get(API + "/skills").with(identity(stranger))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[0].skills[0].state").value("UNKNOWN"));
        var response = mvc.perform(post(API + "/recommendations/refresh").with(identity(user)))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        UUID run = UUID.fromString(json.readTree(response).path("data").path("runId").asText());
        mvc.perform(post(API + "/recommendations/refresh").with(identity(user))).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.runId").value(run.toString()));
        sql.update("UPDATE app.recommendation_runs SET available_at=clock_timestamp() WHERE id=?", run);
        worker.work();
        mvc.perform(get(API + "/recommendations/runs/" + run).with(identity(stranger))).andExpect(status().isNotFound());
        mvc.perform(get(API + "/recommendations").with(identity(user))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.source").value("RULE_BASED")).andExpect(jsonPath("$.data.items.length()").value(2));
        present.set(List.of(available.getLast()));
        mvc.perform(get(API + "/recommendations").with(identity(user))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stale").value(true)).andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].problemId").value(available.getLast().problemId().toString()));
    }

    private void send(Channel channel, Graded event) throws Exception {
        channel.basicPublish("submission.events", KEY, new AMQP.BasicProperties.Builder().contentType("application/json")
                .type(KEY).messageId(event.eventId().toString()).deliveryMode(2).build(), json.writeValueAsBytes(event));
    }

    private Graded grade(UUID user, UUID problem, Instant submit, Instant scored) {
        return new Graded(1, UUID.randomUUID(), UUID.randomUUID(), user, problem, 2, Verdict.ACCEPTED,
                Difficulty.EASY, List.of("array"), submit, scored);
    }

    private Candidate candidate(UUID id, Instant now) {
        return new Candidate(id, 2, "Fixture problem", Difficulty.EASY, List.of("array"), List.of("JAVA"), now);
    }

    private RequestPostProcessor identity(UUID id) {
        return jwt().jwt(token -> token.subject(id.toString())).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private static Path key() {
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            Path file = Files.createTempFile("recommendation-it-", ".pem");
            Files.writeString(file, "-----BEGIN PUBLIC KEY-----\n" + Base64.getMimeEncoder(64, new byte[]{10})
                    .encodeToString(generator.generateKeyPair().getPublic().getEncoded()) + "\n-----END PUBLIC KEY-----\n");
            return file;
        } catch (Exception failure) { throw new IllegalStateException(failure); }
    }

    @AfterAll static void cleanup() throws Exception { Files.deleteIfExists(PUBLIC_KEY); }
}
