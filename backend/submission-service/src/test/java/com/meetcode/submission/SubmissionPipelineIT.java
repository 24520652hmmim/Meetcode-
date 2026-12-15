package com.meetcode.submission;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.submission.fixture.TestEvaluator;
import com.meetcode.submission.outbox.*;
import com.meetcode.submission.integration.messaging.*;
import com.meetcode.submission.integration.messaging.Events.*;
import com.meetcode.submission.domain.SubmissionTypes.*;
import com.meetcode.submission.dto.SubmissionDtos.*;
import com.meetcode.submission.service.*;
import com.meetcode.submission.repository.SubmissionRepository;
import com.meetcode.submission.integration.problem.ProblemMetadataClient;
import com.rabbitmq.client.*;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers @SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test")
class SubmissionPipelineIT {
    @Container static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:17.7-alpine").withDatabaseName("meetcode_submission_it").withInitScript("phase04-init.sql");
    @Container static final RabbitMQContainer BROKER=new RabbitMQContainer("rabbitmq:4.1.6-management-alpine");
    private static final Path PUBLIC;
    static {
        try {
            var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);
            PUBLIC=Files.createTempFile("meetcode-submission-public-",".pem");
            Files.writeString(PUBLIC,"-----BEGIN PUBLIC KEY-----\n"+Base64.getMimeEncoder(64,new byte[]{10}).encodeToString(generator.generateKeyPair().getPublic().getEncoded())+"\n-----END PUBLIC KEY-----\n");
        } catch(Exception failure) { throw new ExceptionInInitializerError("Cannot create ephemeral public key"); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",POSTGRES::getJdbcUrl);registry.add("spring.datasource.username",() -> "it_runtime");registry.add("spring.datasource.password",() -> "synthetic-runtime-only");
        registry.add("spring.liquibase.user",() -> "it_migrator");registry.add("spring.liquibase.password",() -> "synthetic-migrator-only");
        registry.add("spring.rabbitmq.host",BROKER::getHost);registry.add("spring.rabbitmq.port",BROKER::getAmqpPort);
        registry.add("spring.rabbitmq.username",BROKER::getAdminUsername);registry.add("spring.rabbitmq.password",BROKER::getAdminPassword);registry.add("spring.rabbitmq.virtual-host",() -> "/");
        registry.add("meetcode.jwt.public-key-file",PUBLIC::toString);registry.add("meetcode.jwt.issuer",() -> "https://issuer.test");registry.add("meetcode.jwt.audience",() -> "meetcode-api");registry.add("meetcode.jwt.key-id",() -> "test-key");
        registry.add("meetcode.submission.queue.operator-replay",() -> true);
        registry.add("meetcode.submission.queue.max-waiting-age-seconds",() -> 60);
        registry.add("meetcode.submission.relay-enabled",() -> false);registry.add("SUBMISSION_CONSUMER_ENABLED",() -> false);
    }
    @Autowired MockMvc mvc;@Autowired ObjectMapper mapper;@Autowired JdbcTemplate jdbc;
    @Autowired SubmissionService submissions;@Autowired SubmissionRepository repository;
    @Autowired OutboxRepository outbox;@Autowired ConfirmedPublisher publisher;@Autowired EvaluationProtocol protocol;@Autowired EvaluationResultService results;
    @org.springframework.test.context.bean.override.mockito.MockitoBean ProblemMetadataClient metadata;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    com.meetcode.submission.integration.battle.BattleAdmissionClient battleAdmission;
    @Autowired BattleSubmissionLedger battleLedger;
    private static final String PROBLEM=UUID.randomUUID().toString();
    @BeforeEach void metadata() throws Exception {
        for(String table:List.of("test_case_results","submission_results","processed_messages","outbox_events","submission_idempotency","submission_rate_limits","submissions")) jdbc.update("DELETE FROM app."+table);
        try(var connection=connection();var channel=connection.createChannel()) {
            topology(channel);
            for(String queue:List.of("evaluation.requested.v1","submission.evaluation.v1","battle.graded.v1","recommendation.graded.v1","submission.evaluation.dlq.v1")) channel.queuePurge(queue);
        }
        when(metadata.resolve(PROBLEM)).thenReturn(new Metadata(PROBLEM,3,Difficulty.EASY,List.of("math"),List.of(Language.PYTHON),1000,256));
    }
    private Connection connection() throws Exception {
        var factory=new ConnectionFactory();factory.setHost(BROKER.getHost());factory.setPort(BROKER.getAmqpPort());factory.setUsername(BROKER.getAdminUsername());factory.setPassword(BROKER.getAdminPassword());return factory.newConnection();
    }
    private void topology(Channel channel) throws Exception {
        channel.exchangeDeclare("submission.events","topic",true);channel.exchangeDeclare("evaluation.events","topic",true);channel.exchangeDeclare("meetcode.dlx","topic",true);
        channel.queueDeclare("evaluation.requested.v1",true,false,false,null);channel.queueBind("evaluation.requested.v1","submission.events",Events.REQUESTED);
        channel.queueDeclare("submission.evaluation.v1",true,false,false,Map.of("x-dead-letter-exchange","meetcode.dlx","x-dead-letter-routing-key","submission.evaluation.failed.v1"));
        channel.queueBind("submission.evaluation.v1","evaluation.events",Events.STARTED);channel.queueBind("submission.evaluation.v1","evaluation.events",Events.COMPLETED);
        for(String queue:List.of("battle.graded.v1","recommendation.graded.v1")) { channel.queueDeclare(queue,true,false,false,null);channel.queueBind(queue,"submission.events",Events.GRADED); }
        channel.queueDeclare("submission.evaluation.dlq.v1",true,false,false,null);channel.queueBind("submission.evaluation.dlq.v1","meetcode.dlx","submission.evaluation.failed.v1");
    }
    @Test void durableAsyncPipelineAndIndependentGradeQueues() throws Exception {
        UUID user=UUID.randomUUID();var accepted=submissions.create(user,new Create(PROBLEM,Language.PYTHON,"print(3)",null),"pipeline",UUID.randomUUID());
        assertThat(accepted.status()).isEqualTo(Status.PENDING);
        try(var connection=connection();var channel=connection.createChannel()) {
            topology(channel);
            var claim=outbox.claim().orElseThrow();publisher.send(claim);outbox.published(claim);
            assertThat(new TestEvaluator(mapper).processOne(channel)).isTrue();
            var delivery=org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(10)).until(() -> channel.basicGet(Events.RESULTS_QUEUE,false),Objects::nonNull);
            var properties=new org.springframework.amqp.core.MessageProperties();properties.setContentType("application/json");properties.setType(delivery.getProps().getType());
            properties.setReceivedRoutingKey(Events.COMPLETED);properties.setMessageId(delivery.getProps().getMessageId());properties.setCorrelationId(delivery.getProps().getCorrelationId());
            var event=protocol.decode(new org.springframework.amqp.core.Message(delivery.getBody(),properties));
            assertThat(results.apply(event)).isEqualTo(EvaluationResultService.Outcome.COMPLETED);
            assertThat(results.apply(event)).isEqualTo(EvaluationResultService.Outcome.DUPLICATE);
            channel.basicAck(delivery.getEnvelope().getDeliveryTag(),false);
            var grade=outbox.claim().orElseThrow();assertThat(grade.type()).isEqualTo(Events.GRADED);publisher.send(grade);outbox.published(grade);
            assertThat(channel.basicGet("battle.graded.v1",true)).isNotNull();assertThat(channel.basicGet("recommendation.graded.v1",true)).isNotNull();
        }
        mvc.perform(get("/api/v1/submissions/"+accepted.submissionId()).with(jwt().jwt(token -> token.subject(user.toString())).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("ACCEPTED")).andExpect(jsonPath("$.data.sourceCode").doesNotExist());
        mvc.perform(get("/api/v1/submissions/"+accepted.submissionId()).with(jwt().jwt(token -> token.subject(UUID.randomUUID().toString())).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isNotFound());
    }
    @Test void idempotencyRaceAndQuotaAreAtomic() throws Exception {
        UUID user=UUID.randomUUID();Create request=new Create(PROBLEM,Language.PYTHON,"print(1)",null);
        try(var executor=Executors.newFixedThreadPool(2)) {
            var start=new CountDownLatch(1);
            var a=executor.submit(() -> {start.await();return submissions.create(user,request,"same-key",UUID.randomUUID());});
            var b=executor.submit(() -> {start.await();return submissions.create(user,request,"same-key",UUID.randomUUID());});
            start.countDown();assertThat(a.get(15,TimeUnit.SECONDS).submissionId()).isEqualTo(b.get(15,TimeUnit.SECONDS).submissionId());
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.submissions WHERE user_id=?",Integer.class,user)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT sum(accepted_count) FROM app.submission_rate_limits WHERE user_id=?",Integer.class,user)).isEqualTo(1);
        assertThatThrownBy(() -> submissions.create(user,new Create(PROBLEM,Language.PYTHON,"print(2)",null),"same-key",UUID.randomUUID())).isInstanceOf(com.meetcode.submission.exception.ApiException.class);
        when(metadata.resolve(PROBLEM)).thenThrow(new com.meetcode.submission.exception.ApiException(503,"UNAVAILABLE","Synthetic outage"));
        assertThatCode(() -> submissions.create(user,request,"same-key",UUID.randomUUID())).doesNotThrowAnyException();
    }
    @Test void resultBeforeQueueConfirmationNeverRegressesAndSystemErrorHasNoGrade() throws Exception {
        var acceptance=submissions.create(UUID.randomUUID(),new Create(PROBLEM,Language.PYTHON,"print(1)",null),null,UUID.randomUUID());
        var row=repository.find(acceptance.submissionId(),false).orElseThrow();
        var event=new Completed(1,UUID.randomUUID(),UUID.randomUUID(),row.id(),row.attemptId(),Status.SYSTEM_ERROR,null,null,null,null,Instant.now(),FailureCode.INTERNAL_FAILURE,List.of());
        var delivery=new EvaluationProtocol.Delivery(Events.COMPLETED,event.eventId(),event.correlationId(),row.id(),row.attemptId(),event,protocol.fingerprint(List.of(Events.COMPLETED,event)));
        assertThat(results.apply(delivery)).isEqualTo(EvaluationResultService.Outcome.COMPLETED);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.outbox_events WHERE aggregate_id=? AND event_type=?",Integer.class,row.id(),Events.GRADED)).isZero();
        jdbc.update("UPDATE app.submissions SET status='QUEUED' WHERE id=? AND status='PENDING'",row.id());
        assertThat(repository.find(row.id(),false).orElseThrow().status()).isEqualTo(Status.SYSTEM_ERROR);
    }
    @Test void expiredLeaseIsReclaimedAndStalePublisherCannotOverwriteNewOwner() {
        var accepted=submissions.create(UUID.randomUUID(),new Create(PROBLEM,Language.PYTHON,"print(1)",null),null,UUID.randomUUID());
        var first=outbox.claim().orElseThrow();assertThat(outbox.claim()).isEmpty();
        jdbc.update("UPDATE app.outbox_events SET lease_until=clock_timestamp()-interval '1 second' WHERE event_id=?",first.eventId());
        var next=outbox.claim().orElseThrow();assertThat(next.eventId()).isEqualTo(first.eventId());assertThat(next.leaseToken()).isNotEqualTo(first.leaseToken());
        assertThat(outbox.published(first)).isFalse();
        assertThat(repository.find(accepted.submissionId(),false).orElseThrow().status()).isEqualTo(Status.PENDING);
    }
    @Test void conflictingTerminalResultIsQuarantinedWithoutSecondGrade() {
        var accepted=submissions.create(UUID.randomUUID(),new Create(PROBLEM,Language.PYTHON,"print(1)",null),null,UUID.randomUUID());
        var row=repository.find(accepted.submissionId(),false).orElseThrow();
        var one=new Completed(1,UUID.randomUUID(),UUID.randomUUID(),row.id(),row.attemptId(),Status.ACCEPTED,1,1,1L,1L,Instant.now(),null,List.of());
        var two=new Completed(1,UUID.randomUUID(),UUID.randomUUID(),row.id(),row.attemptId(),Status.WRONG_ANSWER,0,1,1L,1L,Instant.now(),null,List.of());
        var first=new EvaluationProtocol.Delivery(Events.COMPLETED,one.eventId(),one.correlationId(),row.id(),row.attemptId(),one,protocol.fingerprint(List.of(Events.COMPLETED,one)));
        var conflict=new EvaluationProtocol.Delivery(Events.COMPLETED,two.eventId(),two.correlationId(),row.id(),row.attemptId(),two,protocol.fingerprint(List.of(Events.COMPLETED,two)));
        assertThat(results.apply(first)).isEqualTo(EvaluationResultService.Outcome.COMPLETED);
        assertThat(results.apply(conflict)).isEqualTo(EvaluationResultService.Outcome.CONFLICT);
        assertThat(repository.find(row.id(),false).orElseThrow().status()).isEqualTo(Status.ACCEPTED);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.outbox_events WHERE aggregate_id=? AND event_type=?",Integer.class,row.id(),Events.GRADED)).isEqualTo(1);
    }

    @Test void lostConnectionRedeliversWithoutDuplicatingTheCanonicalResult() throws Exception {
        var accepted = submissions.create(UUID.randomUUID(), new Create(PROBLEM, Language.PYTHON, "print(1)", null),
                null, UUID.randomUUID());
        var request = outbox.claim().orElseThrow();
        publisher.send(request);
        assertThat(outbox.published(request)).isTrue();

        var lostConnection = connection();
        try {
            var channel = lostConnection.createChannel();
            var unacked = channel.basicGet("evaluation.requested.v1", false);
            assertThat(unacked).isNotNull();
            assertThat(unacked.getProps().getMessageId()).isEqualTo(request.eventId().toString());
        } finally {
            lostConnection.abort();
        }

        try (var connection = connection(); var channel = connection.createChannel()) {
            var delivery = org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(10))
                    .until(() -> channel.basicGet("evaluation.requested.v1", false), Objects::nonNull);
            assertThat(delivery.getEnvelope().isRedeliver()).isTrue();
            assertThat(delivery.getProps().getMessageId()).isEqualTo(request.eventId().toString());

            var job = mapper.readValue(delivery.getBody(), Requested.class);
            var completed = new Completed(1, UUID.randomUUID(), job.correlationId(), job.submissionId(),
                    job.attemptId(), Status.ACCEPTED, 1, 1, 2L, null, Instant.now(), null, List.of());
            var result = new EvaluationProtocol.Delivery(Events.COMPLETED, completed.eventId(), job.correlationId(),
                    job.submissionId(), job.attemptId(), completed, protocol.fingerprint(List.of(Events.COMPLETED, completed)));
            assertThat(results.apply(result)).isEqualTo(EvaluationResultService.Outcome.COMPLETED);
            assertThat(results.apply(result)).isEqualTo(EvaluationResultService.Outcome.DUPLICATE);
            var started = new Started(1, UUID.randomUUID(), job.correlationId(), job.submissionId(), job.attemptId(), Instant.now());
            var lateStart = new EvaluationProtocol.Delivery(Events.STARTED, started.eventId(), job.correlationId(),
                    job.submissionId(), job.attemptId(), started, protocol.fingerprint(List.of(Events.STARTED, started)));
            assertThat(results.apply(lateStart)).isEqualTo(EvaluationResultService.Outcome.LATE_STARTED);
            channel.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.submission_results WHERE submission_id=?",
                Integer.class, accepted.submissionId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.outbox_events WHERE aggregate_id=? AND event_type=?",
                Integer.class, accepted.submissionId(), Events.GRADED)).isEqualTo(1);
    }

    @Test void operatorRearmsOnlyAnEligibleAttemptWithTheOriginalMessage() throws Exception {
        var accepted = submissions.create(UUID.randomUUID(), new Create(PROBLEM, Language.PYTHON, "print(1)", null),
                null, UUID.randomUUID());
        var first = outbox.claim().orElseThrow();
        assertThat(outbox.published(first)).isTrue();
        var submission = repository.find(accepted.submissionId(), false).orElseThrow();
        String path = "/ops/v1/evaluation/" + submission.id() + "/attempts/" + submission.attemptId() + "/replay";
        UUID operator = UUID.randomUUID();
        var admin = jwt().jwt(token -> token.subject(operator.toString())).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        mvc.perform(post(path).with(admin)).andExpect(status().isConflict());

        jdbc.update("UPDATE app.submissions SET updated_at=clock_timestamp()-interval '1 hour' WHERE id=?", submission.id());
        jdbc.update("""
                UPDATE app.outbox_events SET published_at=clock_timestamp()-interval '1 hour',
                    next_attempt_at=clock_timestamp()-interval '1 hour' WHERE event_id=?
                """, first.eventId());
        mvc.perform(post(path).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).with(admin)).andExpect(status().isAccepted());
        mvc.perform(post(path).with(admin)).andExpect(status().isConflict());

        var replay = outbox.claim().orElseThrow();
        assertThat(replay.eventId()).isEqualTo(first.eventId());
        assertThat(replay.correlationId()).isEqualTo(first.correlationId());
        assertThat(replay.payload()).isEqualTo(first.payload());
        assertThat(jdbc.queryForObject("SELECT last_replayed_by FROM app.outbox_events WHERE event_id=?",
                UUID.class, first.eventId())).isEqualTo(operator);
    }

    @Test void unroutablePublishRetainsTheOutboxEventAndRecoversWhenRoutingReturns() throws Exception {
        var accepted = submissions.create(UUID.randomUUID(), new Create(PROBLEM, Language.PYTHON, "print(1)", null),
                null, UUID.randomUUID());
        var first = outbox.claim().orElseThrow();
        try (var connection = connection(); var channel = connection.createChannel()) {
            channel.queueUnbind("evaluation.requested.v1", Events.SUBMISSION_EXCHANGE, Events.REQUESTED);
            try {
                assertThatThrownBy(() -> publisher.send(first)).isInstanceOf(IllegalStateException.class);
                outbox.failed(first, "BROKER_DELIVERY_FAILED");
                assertThat(outbox.backlog()).isEqualTo(1);
                assertThat(repository.find(accepted.submissionId(), false).orElseThrow().status()).isEqualTo(Status.PENDING);
            } finally {
                channel.queueBind("evaluation.requested.v1", Events.SUBMISSION_EXCHANGE, Events.REQUESTED);
            }
            jdbc.update("UPDATE app.outbox_events SET next_attempt_at=clock_timestamp() WHERE event_id=?", first.eventId());
            var retry = outbox.claim().orElseThrow();
            assertThat(retry.eventId()).isEqualTo(first.eventId());
            publisher.send(retry);
            assertThat(outbox.published(retry)).isTrue();
            var receipt = channel.basicGet("evaluation.requested.v1", true);
            assertThat(receipt).isNotNull();
            assertThat(receipt.getProps().getMessageId()).isEqualTo(first.eventId().toString());
        }
        assertThat(repository.find(accepted.submissionId(), false).orElseThrow().status()).isEqualTo(Status.QUEUED);
    }

    @Test void publishedOutboxDoesNotHideAnOldEvaluationBacklog() {
        UUID user = UUID.randomUUID();
        var source = new Create(PROBLEM, Language.PYTHON, "print(1)", null);
        var accepted = submissions.create(user, source, "first", UUID.randomUUID());
        assertThat(outbox.published(outbox.claim().orElseThrow())).isTrue();
        jdbc.update("UPDATE app.submissions SET submitted_at=clock_timestamp()-interval '2 minutes' WHERE id=?",
                accepted.submissionId());
        assertThat(outbox.backlog()).isZero();
        assertThatThrownBy(() -> submissions.create(user, source, "second", UUID.randomUUID()))
                .isInstanceOf(com.meetcode.submission.exception.ApiException.class)
                .hasMessage("Evaluation backlog capacity exceeded");
        assertThat(submissions.create(user, source, "first", UUID.randomUUID()).submissionId())
                .isEqualTo(accepted.submissionId());
    }
    @Test void concurrentBattleSubmissionsUseThePinnedVersionAndTheServerClosesAdmission() throws Exception {
        UUID battle = UUID.randomUUID();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        var request = new Create(PROBLEM, Language.PYTHON, "print(1)", battle);
        var pinned = new com.meetcode.common.BattleContract.Problem(PROBLEM, 2, "Fixture", "EASY",
                List.of("math"), List.of("PYTHON"), 1000, 256, "Fixture statement", "");
        Instant deadline = Instant.now().plusSeconds(30);
        when(battleAdmission.authorize(a, request)).thenReturn(
                new com.meetcode.common.BattleContract.Admission(battle, a, deadline, pinned));
        when(battleAdmission.authorize(b, request)).thenReturn(
                new com.meetcode.common.BattleContract.Admission(battle, b, deadline, pinned));
        UUID gradedId;
        UUID pendingId;
        try (var executor = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            var first = executor.submit(() -> { gate.await(); return submissions.create(a, request, "first", UUID.randomUUID()); });
            var second = executor.submit(() -> { gate.await(); return submissions.create(b, request, "second", UUID.randomUUID()); });
            gate.countDown();
            var firstAccepted = first.get(10, TimeUnit.SECONDS);
            var secondAccepted = second.get(10, TimeUnit.SECONDS);
            gradedId = firstAccepted.submissionId();
            pendingId = secondAccepted.submissionId();
            for (var accepted : List.of(firstAccepted, secondAccepted)) {
                assertThat(accepted.problemVersion()).isEqualTo(2);
                assertThat(repository.find(accepted.submissionId(), false).orElseThrow().battleId()).isEqualTo(battle);
            }
        }
        verify(metadata, never()).resolve(PROBLEM);
        assertThat(battleLedger.snapshot(battle, deadline).sealed()).isFalse();

        var graded = repository.find(gradedId, false).orElseThrow();
        var completed = new Completed(1, UUID.randomUUID(), UUID.randomUUID(), gradedId, graded.attemptId(),
                Status.ACCEPTED, 1, 1, 80L, 2048L, Instant.now(), null, List.of());
        var delivery = new EvaluationProtocol.Delivery(Events.COMPLETED, completed.eventId(), completed.correlationId(),
                gradedId, graded.attemptId(), completed, protocol.fingerprint(List.of(Events.COMPLETED, completed)));
        assertThat(results.apply(delivery)).isEqualTo(EvaluationResultService.Outcome.COMPLETED);
        var canonical = battleLedger.job(gradedId).orElseThrow();
        assertThat(canonical.executionTimeMs()).isEqualTo(80L);
        assertThat(canonical.memoryUsedKb()).isEqualTo(2048L);
        var fixtureCutoff = jdbc.queryForObject("SELECT clock_timestamp()", java.sql.Timestamp.class).toInstant();
        var snapshot = battleLedger.snapshot(battle, fixtureCutoff);
        assertThat(snapshot.sealed()).isTrue();
        assertThat(snapshot.jobs()).contains(canonical).anySatisfy(job -> {
            assertThat(job.id()).isEqualTo(pendingId);
            assertThat(job.executionTimeMs()).isNull();
            assertThat(job.memoryUsedKb()).isNull();
        });

        UUID closed = UUID.randomUUID();
        var late = new Create(PROBLEM, Language.PYTHON, "print(1)", closed);
        Instant expired = Instant.now().minusSeconds(1).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        when(battleAdmission.authorize(a, late)).thenReturn(
                new com.meetcode.common.BattleContract.Admission(closed, a, expired, pinned));
        assertThat(battleLedger.snapshot(closed, expired).sealed()).isTrue();
        assertThatThrownBy(() -> submissions.create(a, late, "late", UUID.randomUUID()))
                .isInstanceOf(com.meetcode.submission.exception.ApiException.class)
                .hasMessage("Battle is closed for submissions");
    }

    @AfterAll static void cleanup() throws Exception { Files.deleteIfExists(PUBLIC); }
}
