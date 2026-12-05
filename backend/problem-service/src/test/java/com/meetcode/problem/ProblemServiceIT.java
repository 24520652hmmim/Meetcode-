package com.meetcode.problem;

import com.fasterxml.jackson.databind.*;
import com.meetcode.problem.domain.ProblemModels.*;
import com.meetcode.problem.migration.ProblemMigrations;
import com.meetcode.problem.repository.ProblemStore;
import com.meetcode.problem.service.*;
import com.meetcode.problem.storage.ArtifactStorage;
import com.mongodb.client.*;
import io.minio.*;
import java.nio.file.*;
import java.security.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.bson.Document;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.testcontainers.containers.*;
import org.testcontainers.containers.startupcheck.OneShotStartupCheckStrategy;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test")
class ProblemServiceIT {
    private static final Network NETWORK=Network.newNetwork();
    private static final GenericContainer<?> MONGO=new GenericContainer<>("mongo:8.0.17")
            .withNetwork(NETWORK).withEnv("MONGO_INITDB_ROOT_USERNAME","it_admin")
            .withEnv("MONGO_INITDB_ROOT_PASSWORD","synthetic-admin-password").withExposedPorts(27017);
    private static final GenericContainer<?> REDIS=new GenericContainer<>("redis:7.4.7-alpine")
            .withNetwork(NETWORK).withCommand("redis-server","--requirepass","synthetic-redis-password").withExposedPorts(6379);
    private static final GenericContainer<?> MINIO=new GenericContainer<>("minio/minio:RELEASE.2025-04-22T22-12-26Z")
            .withNetwork(NETWORK).withNetworkAliases("minio")
            .withEnv("MINIO_ROOT_USER","it_admin").withEnv("MINIO_ROOT_PASSWORD","synthetic-admin-password")
            .withCommand("server","/data").withExposedPorts(9000).waitingFor(Wait.forHttp("/minio/health/ready").forPort(9000));
    private static final Path PUBLIC;
    private static final String SUBMISSION=secret(), EVALUATION=secret(), RECOMMENDATION=secret();
    static {
        try {
            var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);
            PUBLIC=Files.createTempFile("meetcode-problem-public-",".pem");
            Files.writeString(PUBLIC,"-----BEGIN PUBLIC KEY-----\n"+Base64.getMimeEncoder(64,new byte[]{10}).encodeToString(generator.generateKeyPair().getPublic().getEncoded())+"\n-----END PUBLIC KEY-----\n");
        } catch(Exception failure) { throw new ExceptionInInitializerError("Cannot create ephemeral test public key"); }
    }
    private static String secret() { byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    @DynamicPropertySource static void settings(DynamicPropertyRegistry registry) {
        MONGO.start(); REDIS.start(); MINIO.start();
        String mongoUri="mongodb://it_admin:synthetic-admin-password@"+MONGO.getHost()+":"+MONGO.getMappedPort(27017)+"/admin";
        try(var client=MongoClients.create(mongoUri)) {
            client.getDatabase("meetcode_problem_it").runCommand(new Document("createUser","it_problem")
                    .append("pwd","synthetic-problem-password").append("roles",List.of(new Document("role","readWrite").append("db","meetcode_problem_it"))));
        }
        try(var bootstrap=new GenericContainer<>("minio/mc:RELEASE.2025-04-16T18-13-26Z")
                .withNetwork(NETWORK).withEnv("MINIO_ROOT_USER","it_admin").withEnv("MINIO_ROOT_PASSWORD","synthetic-admin-password")
                .withEnv("PROBLEM_S3_ACCESS_KEY","it_problem").withEnv("PROBLEM_S3_SECRET_KEY","synthetic-problem-password")
                .withEnv("PROBLEM_S3_BUCKET","meetcode-testcases-it")
                .withCopyFileToContainer(MountableFile.forHostPath(Path.of("../../infrastructure/minio/init/provision.sh").toAbsolutePath()),"/bootstrap.sh")
                .withCreateContainerCmdModifier(cmd -> cmd.withEntrypoint("/bin/sh"))
                .withCommand("/bootstrap.sh").withStartupCheckStrategy(new OneShotStartupCheckStrategy().withTimeout(Duration.ofMinutes(2)))) { bootstrap.start(); }
        registry.add("spring.data.mongodb.uri",() -> "mongodb://it_problem:synthetic-problem-password@"+MONGO.getHost()+":"+MONGO.getMappedPort(27017)+"/meetcode_problem_it?authSource=meetcode_problem_it&serverSelectionTimeoutMS=2000&socketTimeoutMS=3000");
        registry.add("spring.data.redis.host",REDIS::getHost);registry.add("spring.data.redis.port",() -> REDIS.getMappedPort(6379));
        registry.add("spring.data.redis.password",() -> "synthetic-redis-password");
        registry.add("meetcode.storage.endpoint",() -> "http://"+MINIO.getHost()+":"+MINIO.getMappedPort(9000));
        registry.add("meetcode.storage.access-key",() -> "it_problem");registry.add("meetcode.storage.secret-key",() -> "synthetic-problem-password");
        registry.add("meetcode.storage.bucket",() -> "meetcode-testcases-it"); registry.add("meetcode.storage.region",() -> "us-east-1");
        registry.add("meetcode.jwt.public-key-file",PUBLIC::toString);registry.add("meetcode.jwt.issuer",() -> "https://issuer.test");
        registry.add("meetcode.jwt.audience",() -> "meetcode-api");registry.add("meetcode.jwt.key-id",() -> "test-key");
        registry.add("meetcode.internal.submission-token-hash",() -> digest(SUBMISSION));
        registry.add("meetcode.internal.evaluation-token-hash",() -> digest(EVALUATION));
        registry.add("meetcode.internal.recommendation-token-hash",() -> digest(RECOMMENDATION));
        registry.add("meetcode.problem.cache-ttl-seconds",() -> 1);
    }
    private static String digest(String value) { return ArtifactStorage.checksum(value.getBytes(java.nio.charset.StandardCharsets.US_ASCII)); }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MongoTemplate mongo;
    @Autowired ProblemMigrations migrations;
    @Autowired StringRedisTemplate redis;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean ProblemStore store;
    private org.springframework.test.web.servlet.request.RequestPostProcessor admin() { return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")); }
    private JsonNode data(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsByteArray()).path("data"); }
    private JsonNode create() throws Exception {
        String slug="original-sum-"+UUID.randomUUID().toString().substring(0,8);
        var body=Map.of("slug",slug,"title","Original Sum","statement","Read two integers and print their sum.","difficulty","EASY",
                "skillIds",List.of("math"),"languages",List.of("PYTHON"),"templates",Map.of("PYTHON","a,b=map(int,input().split()); print(a+b)"));
        return data(mvc.perform(post("/api/v1/problems").with(admin()).contentType("application/json").content(json.writeValueAsBytes(body)))
                .andExpect(status().isCreated()).andReturn());
    }
    private long attach(String id,long revision,String visibility,String input,String output) throws Exception {
        return data(mvc.perform(multipart("/api/v1/problems/"+id+"/test-cases").file(new MockMultipartFile("inputFile","ignored","text/plain",input.getBytes()))
                .file(new MockMultipartFile("expectedOutputFile","ignored","text/plain",output.getBytes())).param("visibility",visibility)
                .header("If-Match","\""+revision+"\"").with(admin())).andExpect(status().isCreated()).andReturn()).path("draftRevision").asLong();
    }
    private long ready(String id) throws Exception { long revision=attach(id,1,"PUBLIC","1 2","3");return attach(id,revision,"HIDDEN","314 926","1240"); }
    private MvcResult publish(String id,long revision) throws Exception {
        return mvc.perform(post("/api/v1/problems/"+id+"/publish").with(admin()).header("If-Match","\""+revision+"\"")).andReturn();
    }
    @Test void fullAuthoringPublicationPrivacyArchiveAndPinnedWorkerFlow() throws Exception {
        var draft=create();String id=draft.path("id").asText();
        mvc.perform(get("/api/v1/problems/"+id)).andExpect(status().isNotFound());
        assertThat(publish(id,1).getResponse().getStatus()).isEqualTo(422);
        long revision=ready(id);assertThat(publish(id,revision).getResponse().getStatus()).isEqualTo(200);
        String publicJson=mvc.perform(get("/api/v1/problems/"+id)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(publicJson).contains("1 2").doesNotContain("314 926","1240","HIDDEN","inputKey","Sha256","testCaseId");
        mvc.perform(get("/internal/v1/problems/"+id+"/evaluation-data").param("version",Long.toString(revision)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/v1/problems/"+id+"/evaluation-data").param("version",Long.toString(revision)).with(admin()))
                .andExpect(status().isUnauthorized());
        var manifest=data(mvc.perform(get("/internal/v1/problems/"+id+"/evaluation-data").param("version",Long.toString(revision))
                .header("Authorization","Bearer "+EVALUATION)).andExpect(status().isOk()).andReturn());
        String caseId=manifest.path("manifest").get(1).path("testCaseId").asText();
        mvc.perform(get("/internal/v1/problems/"+id+"/versions/"+revision+"/test-cases/"+caseId+"/output")
                .header("Authorization","Bearer "+SUBMISSION)).andExpect(status().isForbidden());
        mvc.perform(get("/internal/v1/problems/"+id+"/versions/"+revision+"/test-cases/"+caseId+"/output")
                .header("Authorization","Bearer "+EVALUATION)).andExpect(status().isOk()).andExpect(content().bytes("1240".getBytes()));
        mvc.perform(patch("/api/v1/problems/"+id).with(admin()).header("If-Match","\""+(revision+1)+"\"")
                .contentType("application/json").content("{\"title\":\"Private edited title\"}" )).andExpect(status().isOk());
        mvc.perform(get("/api/v1/problems/"+id)).andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("Original Sum"));
        assertThat(publish(id,revision+2).getResponse().getStatus()).isEqualTo(200);
        mvc.perform(delete("/api/v1/problems/"+id).with(admin()).header("If-Match","\""+(revision+3)+"\"")).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/problems/"+id)).andExpect(status().isNotFound());
        mvc.perform(get("/internal/v1/problems/"+id+"/submission-metadata").header("Authorization","Bearer "+SUBMISSION)).andExpect(status().isNotFound());
        mvc.perform(get("/internal/v1/problems/"+id+"/evaluation-data").param("version",Long.toString(revision)).header("Authorization","Bearer "+EVALUATION)).andExpect(status().isOk());
    }
    @Test void concurrentPublishIsIdempotentAndPreparedFailureStaysPrivate() throws Exception {
        String id=create().path("id").asText();long revision=ready(id);
        try(var executor=Executors.newFixedThreadPool(2)) {
            var start=new CountDownLatch(1);
            var a=executor.submit(() -> { start.await();return publish(id,revision).getResponse().getStatus(); });
            var b=executor.submit(() -> { start.await();return publish(id,revision).getResponse().getStatus(); });
            start.countDown();assertThat(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS))).containsOnly(200);
        }
        assertThat(store.require(id).committedVersions()).containsExactly(revision);
        String failed=create().path("id").asText();long expected=ready(failed);
        doThrow(ProblemRules.error(409,"STALE_PROBLEM_REVISION","Synthetic CAS failure")).when(store).mutate(eq(failed),eq(expected),any());
        try {
            assertThat(publish(failed,expected).getResponse().getStatus()).isEqualTo(409);
            assertThat(store.prepared(failed,expected)).isNotNull();
            mvc.perform(get("/internal/v1/problems/"+failed+"/evaluation-data").param("version",Long.toString(expected)).header("Authorization","Bearer "+EVALUATION)).andExpect(status().isNotFound());
        } finally { reset(store); }
        assertThat(publish(failed,expected).getResponse().getStatus()).isEqualTo(200);
    }
    @Test void migrationRepeatPreservesTaxonomyEditsAndQueryPlanUsesPrefixIndex() throws Exception {
        mongo.updateFirst(org.springframework.data.mongodb.core.query.Query.query(org.springframework.data.mongodb.core.query.Criteria.where("_id").is("math")),
                new org.springframework.data.mongodb.core.query.Update().set("label","Edited Math"),SkillTag.class);
        migrations.migrate();migrations.migrate();
        assertThat(mongo.findById("math",SkillTag.class).label()).isEqualTo("Edited Math");
        Document plan=mongo.getCollection("problems").find(new Document("lifecycle","PUBLISHED")
                .append("publicSummary.normalizedTitle",new Document("$gte","original").append("$lt","original\uffff")))
                .hintString("catalog_title_prefix").explain();
        assertThat(plan.toJson()).contains("catalog_title_prefix");
    }
    @Test void cacheOutageCannotBypassAuthoritativeArchiveOrMongoFailure() throws Exception {
        String id=create().path("id").asText();long revision=ready(id);publish(id,revision);
        mvc.perform(get("/api/v1/problems/"+id)).andExpect(status().isOk());
        assertThat(redis.opsForValue().get("meetcode:problem:public:v1:"+id+":"+revision+":detail")).isNotNull();
        org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(4)).until(() -> redis.opsForValue().get("meetcode:problem:public:v1:"+id+":"+revision+":detail")==null);
        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
        try { mvc.perform(get("/api/v1/problems/"+id)).andExpect(status().isOk()); }
        finally { REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec(); }
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("synthetic outage")).when(store).require(id);
        try { mvc.perform(get("/api/v1/problems/"+id)).andExpect(status().isServiceUnavailable()); }
        finally { reset(store); }
        mvc.perform(delete("/api/v1/problems/"+id).with(admin()).header("If-Match","\""+(revision+1)+"\"")).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/problems/"+id)).andExpect(status().isNotFound());
    }
    @Test void anonymousAndUserCannotAuthorAndRevisionsAreRequired() throws Exception {
        mvc.perform(post("/api/v1/problems").contentType("application/json").content("{}" )).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/problems").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER")))
                .contentType("application/json").content("{}" )).andExpect(status().isForbidden());
        String id=create().path("id").asText();
        mvc.perform(patch("/api/v1/problems/"+id).with(admin()).contentType("application/json").content("{\"title\":\"Next\"}" )).andExpect(status().isPreconditionRequired());
        mvc.perform(get("/api/v1/problems").param("sort","unknown")).andExpect(status().isBadRequest());
    }
    @AfterAll static void cleanup() throws Exception {
        try { MONGO.stop();REDIS.stop();MINIO.stop(); } finally { NETWORK.close();Files.deleteIfExists(PUBLIC); }
    }
}
