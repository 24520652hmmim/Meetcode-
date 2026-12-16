package com.meetcode.user;

import com.fasterxml.jackson.databind.*;
import com.meetcode.user.security.RefreshCookies;
import com.meetcode.user.service.BattleRatingService;
import com.meetcode.user.service.LeaderboardService;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.sql.DriverManager;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.context.annotation.Import(RbacFixtureConfiguration.class)
class AuthenticationIT {
    private static final String BATTLE_TOKEN = "synthetic-battle-token-for-user-service-testing-only";
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.7-alpine")
            .withDatabaseName("meetcode_user_it").withInitScript("phase02-init.sql");
    private static final Path KEYS;
    static {
        try {
            KEYS = Files.createTempDirectory("meetcode-auth-it-");
            var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048);
            var pair = generator.generateKeyPair();
            pem(KEYS.resolve("public.pem"), "PUBLIC KEY", pair.getPublic().getEncoded());
            pem(KEYS.resolve("private.pem"), "PRIVATE KEY", pair.getPrivate().getEncoded());
        } catch (Exception failure) { throw new ExceptionInInitializerError("Cannot create ephemeral test keys"); }
    }
    private static void pem(Path path, String kind, byte[] bytes) throws Exception {
        Files.writeString(path, "-----BEGIN " + kind + "-----\n"
                + Base64.getMimeEncoder(64, new byte[]{10}).encodeToString(bytes)
                + "\n-----END " + kind + "-----\n");
        try { Files.setPosixFilePermissions(path, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")); }
        catch (UnsupportedOperationException ignored) { /* Native Windows ACL controlled by test runner. */ }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "it_runtime");
        registry.add("spring.datasource.password", () -> "synthetic-runtime-only");
        registry.add("spring.liquibase.user", () -> "it_migrator");
        registry.add("spring.liquibase.password", () -> "synthetic-migrator-only");
        registry.add("meetcode.jwt.issuer", () -> "https://issuer.test");
        registry.add("meetcode.jwt.audience", () -> "meetcode-api");
        registry.add("meetcode.jwt.key-id", () -> "test-key");
        registry.add("meetcode.jwt.public-key-file", () -> KEYS.resolve("public.pem").toString());
        registry.add("meetcode.auth.private-key-file", () -> KEYS.resolve("private.pem").toString());
        registry.add("meetcode.auth.allowed-origins", () -> "http://localhost:5173");
        registry.add("meetcode.auth.bcrypt-cost", () -> "10");
        registry.add("meetcode.auth.rate-ip-limit", () -> "1000");
        registry.add("meetcode.auth.rate-account-limit", () -> "100");
        registry.add("BATTLE_USER_CALLER_TOKEN_HASH", () -> {
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(BATTLE_TOKEN.getBytes(StandardCharsets.US_ASCII)));
            } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
        });
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired BattleRatingService ratings;
    @Autowired LeaderboardService leaderboard;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.meetcode.user.security.JwtIssuer issuer;
    private static final String PASSWORD = "synthetic-long-passphrase";
    private static final String ORIGIN = "http://localhost:5173";
    private record Login(String access, Cookie cookie) {
        @Override public String toString() { return "Login[redacted]"; }
    }
    private MvcResult register(String username, String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").header("Origin", ORIGIN).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("username", username, "email", email,
                        "password", PASSWORD, "displayName", "Synthetic User")))).andReturn();
    }
    private Login login(String identifier) throws Exception {
        var result = mvc.perform(post("/api/v1/auth/login").header("Origin", ORIGIN).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("identifier", identifier, "password", PASSWORD))))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store")).andReturn();
        var body = json.readTree(result.getResponse().getContentAsByteArray());
        String setCookie = result.getResponse().getHeader("Set-Cookie");
        String raw = setCookie.substring(setCookie.indexOf('=') + 1, setCookie.indexOf(';'));
        return new Login(body.path("data").path("accessToken").asText(), new Cookie(RefreshCookies.NAME, raw));
    }
    private MvcResult refresh(Cookie cookie) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").header("Origin", ORIGIN).cookie(cookie)).andReturn();
    }
    @Test void loginProfileRefreshLogoutAndPrivateFieldIsolation() throws Exception {
        String name = "flow_" + UUID.randomUUID().toString().substring(0, 8);
        assertThat(register(name, name + "@example.test").getResponse().getStatus()).isEqualTo(201);
        Login login = login(name);
        var profile = mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + login.access()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.rating").value(1200))
                .andExpect(jsonPath("$.data.roles[0]").value("USER")).andReturn();
        String id = json.readTree(profile.getResponse().getContentAsByteArray()).path("data").path("id").asText();
        mvc.perform(get("/api/v1/users/" + id).header("Authorization", "Bearer " + login.access()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.email").doesNotExist())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
        mvc.perform(get("/api/v1/users/" + id + "/rating-history").header("Authorization", "Bearer " + login.access()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(patch("/api/v1/users/me").header("Authorization", "Bearer " + login.access())
                .contentType("application/json").content("{\"displayName\":\"Updated\",\"rating\":9000}"))
                .andExpect(status().isBadRequest());
        MvcResult rotated = refresh(login.cookie());
        assertThat(rotated.getResponse().getStatus()).isEqualTo(200);
        assertThat(refresh(login.cookie()).getResponse().getStatus()).isEqualTo(401);
        mvc.perform(post("/api/v1/auth/logout").header("Origin", ORIGIN).cookie(login.cookie())
                .header("Authorization", "Bearer expired-or-invalid"))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        mvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").cookie(login.cookie())).andExpect(status().isForbidden());
    }
    @Test void concurrentDeliveriesApplyOneRatingChangePerBattle() throws Exception {
        String firstName = "elo_" + UUID.randomUUID().toString().substring(0, 8);
        String secondName = "elo_" + UUID.randomUUID().toString().substring(0, 8);
        assertThat(register(firstName, firstName + "@example.test").getResponse().getStatus()).isEqualTo(201);
        assertThat(register(secondName, secondName + "@example.test").getResponse().getStatus()).isEqualTo(201);
        var first = jdbc.queryForObject("SELECT id FROM app.users WHERE username=?", UUID.class, firstName);
        var second = jdbc.queryForObject("SELECT id FROM app.users WHERE username=?", UUID.class, secondName);
        var battle = UUID.randomUUID();
        var finished = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        var result = new BattleRatingService.Result(UUID.randomUUID(), battle, first, second, first, "ACCEPTED", finished);
        var replay = new BattleRatingService.Result(UUID.randomUUID(), battle, first, second, first, "ACCEPTED", finished);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var a = executor.submit(() -> { start.await(); ratings.apply(result); return null; });
            var b = executor.submit(() -> { start.await(); ratings.apply(replay); return null; });
            start.countDown();
            a.get(10, TimeUnit.SECONDS);
            b.get(10, TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForObject("SELECT rating FROM app.users WHERE id=?", Integer.class, first)).isEqualTo(1216);
        assertThat(jdbc.queryForObject("SELECT rating FROM app.users WHERE id=?", Integer.class, second)).isEqualTo(1184);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.rating_histories WHERE battle_id=?", Long.class, battle)).isEqualTo(2L);
        assertThat(jdbc.queryForObject("SELECT delta FROM app.rating_histories WHERE battle_id=? AND user_id=?",
                Integer.class, battle, first)).isEqualTo(16);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.leaderboard_changes WHERE user_id IN (?,?)",
                Long.class, first, second)).isEqualTo(2L);
        assertThat(leaderboard.rank(first).rank()).isLessThan(leaderboard.rank(second).rank());
    }

    @Test void internalRatingRequiresScopedMachineCredential() throws Exception {
        String name = "scope_" + UUID.randomUUID().toString().substring(0, 8);
        assertThat(register(name, name + "@example.test").getResponse().getStatus()).isEqualTo(201);
        var user = jdbc.queryForObject("SELECT id FROM app.users WHERE username=?", UUID.class, name);
        String path = "/internal/v1/users/" + user + "/rating";
        mvc.perform(get(path).header("Authorization", "Bearer " + login(name).access())).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", "Bearer " + BATTLE_TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rating").value(1200)).andExpect(jsonPath("$.data.email").doesNotExist());
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + BATTLE_TOKEN)).andExpect(status().isUnauthorized());
    }

    @Test void concurrentCanonicalRegistrationHasOneWinner() throws Exception {
        String base = "race_" + UUID.randomUUID().toString().substring(0, 8);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var a = executor.submit(() -> { start.await(); return register(base.toUpperCase(Locale.ROOT), base + "@example.test").getResponse().getStatus(); });
            var b = executor.submit(() -> { start.await(); return register(" " + base + " ", base.toUpperCase(Locale.ROOT) + "@EXAMPLE.TEST").getResponse().getStatus(); });
            start.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(201, 409);
        }
    }
    @Test void concurrentRefreshRevokesFamilyButNotIndependentLogin() throws Exception {
        String name = "reuse_" + UUID.randomUUID().toString().substring(0, 8);
        register(name, name + "@example.test");
        Login first = login(name), independent = login(name);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var a = executor.submit(() -> { start.await(); return refresh(first.cookie()).getResponse().getStatus(); });
            var b = executor.submit(() -> { start.await(); return refresh(first.cookie()).getResponse().getStatus(); });
            start.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 401);
        }
        String family = jdbc.queryForObject("select family_id::text from app.refresh_tokens where token_hash = ?", String.class,
                com.meetcode.user.security.RefreshSecrets.digest(first.cookie().getValue()));
        assertThat(jdbc.queryForObject("select count(*) from app.refresh_tokens where family_id = ?::uuid and revoked_at is null", Integer.class, family)).isZero();
        assertThat(refresh(independent.cookie()).getResponse().getStatus()).isEqualTo(200);
    }
    @Test void adminRoleCannotBeInjectedAndJwtRolesProtectFixture() throws Exception {
        String name = "rbac_" + UUID.randomUUID().toString().substring(0, 8);
        register(name, name + "@example.test");
        Login normal = login(name);
        mvc.perform(get("/test/security/admin").header("Authorization", "Bearer " + normal.access())
                .header("X-Roles", "ADMIN")).andExpect(status().isForbidden());
        mvc.perform(get("/test/security/admin")).andExpect(status().isUnauthorized());
        // Only a disposable test fixture writes the reference role association, never a public API.
        UUID id = jdbc.queryForObject("select id from app.users where username = ?", UUID.class, name);
        jdbc.update("insert into app.user_roles(user_id, role_id) values (?, 2)", id);
        Login admin = login(name);
        mvc.perform(get("/test/security/admin").header("Authorization", "Bearer " + admin.access()))
                .andExpect(status().isOk());
    }
    @Test void expiredAndDisabledFamiliesCannotRefreshAndOriginIsMandatory() throws Exception {
        String name = "expiry_" + UUID.randomUUID().toString().substring(0, 8);
        register(name, name + "@example.test");
        Login session = login(name);
        mvc.perform(post("/api/v1/auth/refresh").cookie(session.cookie()).header("Origin", "https://untrusted.test"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
        UUID id = jdbc.queryForObject("select id from app.users where username = ?", UUID.class, name);
        jdbc.update("update app.users set status='DISABLED' where id=?", id);
        assertThat(refresh(session.cookie()).getResponse().getStatus()).isEqualTo(401);
        jdbc.update("update app.users set status='ACTIVE' where id=?", id);
        Login expired = login(name);
        // Expire a fresh disposable family while retaining valid schema timestamp constraints.
        jdbc.update("update app.refresh_tokens set created_at=now()-interval '2 days', "
                + "expires_at=now()-interval '1 day', family_expires_at=now()-interval '1 day' where token_hash=?",
                com.meetcode.user.security.RefreshSecrets.digest(expired.cookie().getValue()));
        assertThat(refresh(expired.cookie()).getResponse().getStatus()).isEqualTo(401);
    }
    @Test void concurrentLogoutAndRefreshLeaveNoActiveFamily() throws Exception {
        String name = "logout_" + UUID.randomUUID().toString().substring(0, 8);
        register(name, name + "@example.test");
        Login session = login(name);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var refresh = executor.submit(() -> { start.await(); return refresh(session.cookie()).getResponse().getStatus(); });
            var logout = executor.submit(() -> { start.await(); return mvc.perform(post("/api/v1/auth/logout")
                    .header("Origin", ORIGIN).cookie(session.cookie())).andReturn().getResponse().getStatus(); });
            start.countDown();
            assertThat(logout.get(15, TimeUnit.SECONDS)).isEqualTo(204);
            assertThat(refresh.get(15, TimeUnit.SECONDS)).isIn(200, 401);
        }
        UUID family = jdbc.queryForObject("select family_id from app.refresh_tokens where token_hash=?", UUID.class,
                com.meetcode.user.security.RefreshSecrets.digest(session.cookie().getValue()));
        assertThat(jdbc.queryForObject("select count(*) from app.refresh_tokens where family_id=? and revoked_at is null",
                Integer.class, family)).isZero();
    }
    @Test void profilePatchAndStableHistoryPaginationRejectInvalidBounds() throws Exception {
        String name = "pages_" + UUID.randomUUID().toString().substring(0, 8);
        register(name, name + "@example.test");
        Login session = login(name);
        UUID id = jdbc.queryForObject("select id from app.users where username=?", UUID.class, name);
        mvc.perform(patch("/api/v1/users/me").header("Authorization", "Bearer " + session.access())
                .contentType("application/json").content("{\"displayName\":\" New Name \"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayName").value("New Name"));
        java.time.Instant same = java.time.Instant.parse("2026-12-05T00:00:00Z");
        for (int index=1; index<=3; index++) {
            jdbc.update("insert into app.rating_histories(id,user_id,battle_id,old_rating,new_rating,created_at) values(?,?,?,?,?,?)",
                    UUID.fromString("00000000-0000-0000-0000-00000000000"+index), id, UUID.randomUUID(), 1200, 1200,
                    java.sql.Timestamp.from(same));
        }
        mvc.perform(get("/api/v1/users/"+id+"/rating-history?page=0&size=2").header("Authorization","Bearer "+session.access()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].id").value("00000000-0000-0000-0000-000000000003"))
                .andExpect(jsonPath("$.data.hasNext").value(true));
        mvc.perform(get("/api/v1/users/"+id+"/rating-history?page=1&size=2").header("Authorization","Bearer "+session.access()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items.length()").value(1));
        mvc.perform(get("/api/v1/users/"+id+"/rating-history?size=101").header("Authorization","Bearer "+session.access()))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/users/"+id+"/rating-history?page=-1").header("Authorization","Bearer "+session.access()))
                .andExpect(status().isBadRequest());
    }
    @Test void failedIssuanceRollsBackReplacementAndLeavesOldSecretUsable() throws Exception {
        String name = "rollback_" + UUID.randomUUID().toString().substring(0, 8);
        register(name, name + "@example.test");
        Login session = login(name);
        org.mockito.Mockito.doThrow(new IllegalStateException("synthetic failure"))
                .when(issuer).issue(org.mockito.ArgumentMatchers.any(com.meetcode.user.domain.User.class));
        try {
            assertThat(refresh(session.cookie()).getResponse().getStatus()).isEqualTo(500);
            UUID family = jdbc.queryForObject("select family_id from app.refresh_tokens where token_hash=?", UUID.class,
                    com.meetcode.user.security.RefreshSecrets.digest(session.cookie().getValue()));
            assertThat(jdbc.queryForObject("select count(*) from app.refresh_tokens where family_id=?", Integer.class, family)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from app.refresh_tokens where family_id=? and revoked_at is null", Integer.class, family)).isEqualTo(1);
        } finally { org.mockito.Mockito.reset(issuer); }
        assertThat(refresh(session.cookie()).getResponse().getStatus()).isEqualTo(200);
    }
    @Test void runtimeCannotCreateTablesOrReadMigrationMetadata() throws Exception {
        try (var connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), "it_runtime", "synthetic-runtime-only")) {
            assertThatThrownBy(() -> connection.createStatement().execute("create table app.forbidden(id int)"))
                    .isInstanceOf(java.sql.SQLException.class);
            assertThatThrownBy(() -> connection.createStatement().execute("select * from migration.databasechangelog"))
                    .isInstanceOf(java.sql.SQLException.class);
        }
    }
    @Test void liquibaseSecondUpdateIsNoOp() throws Exception {
        int before;
        try (var connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), "it_migrator", "synthetic-migrator-only")) {
            var database = liquibase.database.DatabaseFactory.getInstance().findCorrectDatabaseImplementation(
                    new liquibase.database.jvm.JdbcConnection(connection));
            database.setDefaultSchemaName("app"); database.setLiquibaseSchemaName("migration");
            try (var runner = new liquibase.Liquibase("db/changelog/db.changelog-master.yaml",
                    new liquibase.resource.ClassLoaderResourceAccessor(), database)) {
                before = runner.getDatabase().getRanChangeSetList().size();
                runner.update(new liquibase.Contexts(), new liquibase.LabelExpression());
                assertThat(runner.getDatabase().getRanChangeSetList()).hasSize(before);
                assertThat(runner.listUnrunChangeSets(new liquibase.Contexts(), new liquibase.LabelExpression())).isEmpty();
            }
        }
    }
    @AfterAll static void removeKeys() throws Exception {
        Files.deleteIfExists(KEYS.resolve("private.pem")); Files.deleteIfExists(KEYS.resolve("public.pem")); Files.deleteIfExists(KEYS);
    }
}
