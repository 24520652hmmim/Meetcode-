package com.meetcode.submission.integration.battle;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.common.ApiResponse;
import com.meetcode.common.BattleContract.Admission;
import com.meetcode.common.BattleContract.Check;
import com.meetcode.submission.dto.SubmissionDtos.Create;
import com.meetcode.submission.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.util.UUID;

@Component
public final class BattleAdmissionClient {
    private final RestClient client;
    private final ObjectMapper mapper;
    private final String credential;

    public BattleAdmissionClient(ObjectMapper mapper, Environment environment,
                                 @Value("${SUBMISSION_BATTLE_BASE_URL:http://127.0.0.1:8085}") URI base,
                                 @Value("${SUBMISSION_BATTLE_CALLER_TOKEN:}") String credential) {
        this.mapper = mapper;
        this.credential = credential;
        boolean local = environment.acceptsProfiles(Profiles.of("local", "test"));
        if (!credential.isBlank() && (base.getHost() == null || base.getUserInfo() != null || base.getQuery() != null
                || base.getFragment() != null || !(base.getPath().isEmpty() || base.getPath().equals("/"))
                || !("https".equals(base.getScheme()) || local && "http".equals(base.getScheme()))
                || !credential.matches("[A-Za-z0-9_-]{43,128}"))) throw new IllegalArgumentException("Invalid Battle client configuration");
        var factory = new SimpleClientHttpRequestFactory() {
            @Override protected void prepareConnection(java.net.HttpURLConnection connection, String method)
                    throws java.io.IOException {
                super.prepareConnection(connection, method);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(2500);
        client = RestClient.builder().baseUrl(base.toString()).requestFactory(factory).build();
    }

    public Admission authorize(UUID user, Create request) {
        if (credential.isBlank()) throw new ApiException(422, "BATTLE_SUBMISSIONS_NOT_ENABLED", "Battle submissions are not enabled");
        try {
            Admission result = client.post().uri("/internal/v1/battles/{id}/admission", request.battleId())
                    .headers(headers -> headers.setBearerAuth(credential))
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .body(new Check(user, request.problemId(), request.language().name()))
                    .exchange((sent, response) -> {
                        int code = response.getStatusCode().value();
                        if (code == 404) throw new ApiException(404, "BATTLE_NOT_FOUND", "Battle not found");
                        if (code == 409) throw new ApiException(409, "BATTLE_NOT_ACTIVE", "Battle is closed for submissions");
                        if (code == 422) throw new ApiException(422, "BATTLE_SUBMISSION_MISMATCH", "Problem or language does not match the battle");
                        if (code != 200) throw unavailable();
                        byte[] bytes = response.getBody().readNBytes(131073);
                        if (bytes.length > 131072) throw unavailable();
                        var body = mapper.readValue(bytes, new TypeReference<ApiResponse<Admission>>() {});
                        if (!body.success()) throw unavailable();
                        return body.data();
                    });
            if (result == null || !request.battleId().equals(result.battleId()) || !user.equals(result.userId())
                    || result.deadline() == null || result.problem() == null
                    || !request.problemId().equals(result.problem().id())
                    || !result.problem().languages().contains(request.language().name())) throw unavailable();
            return result;
        } catch (ApiException safe) {
            throw safe;
        } catch (RuntimeException failure) {
            throw unavailable();
        }
    }

    private static ApiException unavailable() { return new ApiException(503, "BATTLE_SERVICE_UNAVAILABLE", "Battle admission temporarily unavailable"); }
}
