package com.meetcode.battle.integration;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.battle.config.BattleSettings;
import com.meetcode.battle.domain.Battles.Language;
import com.meetcode.battle.exception.ApiException;
import com.meetcode.common.ApiResponse;
import com.meetcode.common.BattleContract.*;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

@Component
public final class BattleClients {
    private static final int MAX_BODY_BYTES = 128 * 1024;
    private final RestClient user;
    private final RestClient problem;
    private final RestClient submission;
    private final BattleSettings settings;
    private final ObjectMapper mapper;

    public BattleClients(BattleSettings settings, ObjectMapper mapper, Environment environment) {
        this.settings = settings;
        this.mapper = mapper;
        boolean local = !settings.enabled() || environment.acceptsProfiles(Profiles.of("local", "test"));
        user = client(settings.userUrl(), local);
        problem = client(settings.problemUrl(), local);
        submission = client(settings.submissionUrl(), local);
        if (settings.maxRange() < settings.initialRange()) throw new IllegalArgumentException("Invalid battle rating range");
        if (settings.enabled() && (!token(settings.submissionToken())
                || settings.submissionTokenHash() == null || !settings.submissionTokenHash().matches("[0-9a-f]{64}"))) {
            throw new IllegalArgumentException("Battle requires separately provisioned machine credentials");
        }
    }

    private RestClient client(URI uri, boolean local) {
        if (uri == null || uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null
                || uri.getFragment() != null || !(uri.getPath().isEmpty() || uri.getPath().equals("/"))
                || !("https".equals(uri.getScheme()) || local && "http".equals(uri.getScheme()))) {
            throw new IllegalArgumentException("Battle service URLs must be trusted origins");
        }
        var factory = new SimpleClientHttpRequestFactory() {
            @Override protected void prepareConnection(java.net.HttpURLConnection connection, String method)
                    throws java.io.IOException {
                super.prepareConnection(connection, method);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(2500);
        return RestClient.builder().baseUrl(uri.toString()).requestFactory(factory).build();
    }

    public int rating(UUID userId, String bearer) {
        Rating profile = get(user.get().uri("/api/v1/users/me").headers(headers -> headers.setBearerAuth(bearer)),
                Rating.class, 0);
        if (!userId.equals(profile.id()) || profile.rating() < 0 || profile.rating() > 100000) throw invalid();
        return profile.rating();
    }

    public Problem select(Language language) {
        Catalog catalog = get(problem.get().uri(builder -> builder.path("/api/v1/problems")
                .queryParam("language", language.name()).queryParam("size", 30).build()), Catalog.class, 0);
        if (catalog.items() == null || catalog.items().isEmpty())
            throw new ApiException(503, "BATTLE_PROBLEM_UNAVAILABLE", "No published problem supports this language");
        int start = ThreadLocalRandom.current().nextInt(catalog.items().size());
        for (int offset = 0; offset < Math.min(3, catalog.items().size()); offset++) {
            var item = catalog.items().get((start + offset) % catalog.items().size());
            if (item == null || item.id() == null || item.version() < 1) continue;
            UUID id;
            try { id = UUID.fromString(item.id()); } catch (IllegalArgumentException invalid) { continue; }
            Detail detail = get(problem.get().uri("/api/v1/problems/{id}", id), Detail.class, 404);
            if (detail == null || !item.id().equals(detail.id()) || item.version() != detail.version()
                    || detail.languages() == null || !detail.languages().contains(language.name())) continue;
            return new Problem(detail.id(), detail.version(), detail.title(), detail.difficulty(),
                    detail.skills().stream().map(Skill::id).toList(), detail.languages(),
                    detail.timeLimitMs(), detail.memoryLimitMb(), detail.statement(), detail.constraints());
        }
        throw new ApiException(503, "BATTLE_PROBLEM_UNAVAILABLE", "Published problem changed; retry matching");
    }

    public Snapshot snapshot(UUID battle, java.time.Instant deadline) {
        return get(submission.get().uri(builder -> builder.path("/internal/v1/battle-submissions/battles/{id}")
                        .queryParam("deadline", "{deadline}").build(battle, deadline))
                .headers(headers -> headers.setBearerAuth(settings.submissionToken())), Snapshot.class, 0);
    }

    public Job gradedJob(UUID submissionId) {
        return get(submission.get().uri("/internal/v1/battle-submissions/{id}", submissionId)
                .headers(headers -> headers.setBearerAuth(settings.submissionToken())), Job.class, 204);
    }

    private <T> T get(RestClient.RequestHeadersSpec<?> request, Class<T> type, int missingStatus) {
        JavaType envelope = mapper.getTypeFactory().constructParametricType(ApiResponse.class, type);
        try {
            return request.exchange((sent, response) -> {
                int status = response.getStatusCode().value();
                if (status == missingStatus) return null;
                if (status != 200) throw invalid();
                byte[] bytes = response.getBody().readNBytes(MAX_BODY_BYTES + 1);
                if (bytes.length > MAX_BODY_BYTES) throw invalid();
                ApiResponse<T> result = mapper.readValue(bytes, envelope);
                if (result == null || !result.success()) throw invalid();
                return Objects.requireNonNull(result.data());
            });
        } catch (RuntimeException invalid) {
            throw invalid();
        }
    }

    private static boolean token(String value) { return value != null && value.matches("[A-Za-z0-9_-]{43,128}"); }
    private static ApiException invalid() {
        return new ApiException(503, "BATTLE_DEPENDENCY_UNAVAILABLE", "A battle dependency is temporarily unavailable");
    }

    private record Rating(UUID id, int rating) {}
    private record Catalog(List<CatalogItem> items) {}
    private record CatalogItem(String id, long version) {}
    private record Detail(String id, long version, String title, String difficulty, List<Skill> skills,
                          List<String> languages, int timeLimitMs, int memoryLimitMb, String statement, String constraints) {}
    private record Skill(String id) {}
}
