package com.meetcode.recommendation.service;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.common.ApiResponse;
import com.meetcode.recommendation.config.RecommendationSettings;
import com.meetcode.recommendation.domain.Recommendations.*;
import com.meetcode.recommendation.exception.ApiException;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class CandidateClient {
    private static final String PATH = "/internal/v1/problems/recommendation-candidates";
    private final RestClient http;
    private final ObjectMapper mapper;
    private final RecommendationSettings settings;

    public CandidateClient(RecommendationSettings settings, ObjectMapper mapper, Environment environment) {
        this.settings = settings;
        this.mapper = mapper;
        var url = settings.problemUrl();
        boolean local = !settings.enabled() || environment.acceptsProfiles(Profiles.of("local", "test"));
        if (url.getHost() == null || url.getUserInfo() != null || url.getRawQuery() != null || url.getRawFragment() != null
                || !url.getRawPath().matches("/?") || !("https".equals(url.getScheme()) || local && "http".equals(url.getScheme())))
            throw new IllegalArgumentException("A trusted Problem Service origin is required");
        if (settings.enabled() && !settings.problemToken().matches("[A-Za-z0-9_-]{43,128}"))
            throw new IllegalArgumentException("Recommendation requires a scoped Problem Service token");
        var factory = new SimpleClientHttpRequestFactory() {
            @Override protected void prepareConnection(HttpURLConnection connection, String method) throws java.io.IOException {
                super.prepareConnection(connection, method);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(2000);
        http = RestClient.builder().baseUrl(url.toString()).requestFactory(factory).build();
    }

    public List<Tag> taxonomy() {
        var result = this.<List<Tag>>read(http.get().uri("/api/v1/skills"), listOf(Tag.class));
        return result.stream().filter(Tag::active).toList();
    }

    public Pool candidates(List<String> skills, List<Difficulty> difficulties) {
        Map<UUID, Candidate> found = new LinkedHashMap<>();
        List<String> versions = new ArrayList<>();
        if (!skills.isEmpty() || !difficulties.isEmpty()) collect(found, versions, skills, difficulties, 0);
        if (found.size() < 100 && collect(found, versions, List.of(), List.of(), 0) && found.size() < 100)
            collect(found, versions, List.of(), List.of(), 1);
        try {
            String version = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(String.join(":", versions).getBytes(StandardCharsets.UTF_8)));
            return new Pool(List.copyOf(found.values()), version);
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private boolean collect(Map<UUID, Candidate> target, List<String> versions, List<String> skills,
                            List<Difficulty> difficulties, int page) {
        var result = this.<Page>read(post(PATH, Map.of("skillIds", skills, "difficulties", difficulties, "page", page, "size", 50)),
                mapper.constructType(Page.class));
        versions.add(result.catalogVersion());
        for (var candidate : result.items()) target.putIfAbsent(candidate.problemId(), candidate);
        return result.hasNext();
    }

    public List<Candidate> revalidate(List<UUID> ids) {
        if (ids.isEmpty()) return List.of();
        return read(post(PATH + "/validate", Map.of("problemIds", ids)), listOf(Candidate.class));
    }

    private RestClient.RequestHeadersSpec<?> post(String path, Object body) {
        return http.post().uri(path).headers(headers -> headers.setBearerAuth(settings.problemToken()))
                .contentType(MediaType.APPLICATION_JSON).body(body);
    }

    private JavaType listOf(Class<?> element) { return mapper.getTypeFactory().constructCollectionType(List.class, element); }

    private <T> T read(RestClient.RequestHeadersSpec<?> request, JavaType type) {
        JavaType envelope = mapper.getTypeFactory().constructParametricType(ApiResponse.class, type);
        try {
            return request.exchange((sent, response) -> {
                if (response.getStatusCode().value() != 200) throw unavailable();
                byte[] data = response.getBody().readNBytes(1_048_577);
                if (data.length > 1_048_576) throw unavailable();
                ApiResponse<T> result = mapper.readValue(data, envelope);
                if (result == null || !result.success() || result.data() == null) throw unavailable();
                return result.data();
            });
        } catch (RuntimeException failure) { throw unavailable(); }
    }

    private static ApiException unavailable() {
        return new ApiException(503, "RECOMMENDATION_CATALOG_UNAVAILABLE", "Problem catalog is temporarily unavailable");
    }
}
