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
        registry.add("meetcode.submission.relay-enabled",() -> false);registry.add("SUBMISSION_CONSUMER_ENABLED",() -> false);
    }
    @Autowired MockMvc mvc;@Autowired ObjectMapper mapper;@Autowired JdbcTemplate jdbc;
    @Autowired SubmissionService submissions;@Autowired SubmissionRepository repository;
    @Autowired OutboxRepository outbox;@Autowired ConfirmedPublisher publisher;@Autowired EvaluationProtocol protocol;@Autowired EvaluationResultService results;
    @org.springframework.test.context.bean.override.mockito.MockitoBean ProblemMetadataClient metadata;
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
    @AfterAll static void cleanup() throws Exception { Files.deleteIfExists(PUBLIC); }
}
