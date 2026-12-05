package com.meetcode.submission.integration.problem;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.meetcode.common.ApiResponse;
import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.submission.dto.SubmissionDtos.Metadata;
import com.meetcode.submission.exception.ApiException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import org.springframework.http.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class ProblemMetadataClient {
    private final RestClient client;
    private final SubmissionSettings settings;
    private final ObjectMapper mapper;
    public ProblemMetadataClient(SubmissionSettings settings,ObjectMapper mapper,org.springframework.core.env.Environment environment) {
        this.settings=settings;this.mapper=mapper;
        URI base=URI.create(settings.problemBaseUrl());
        if(!Set.of("http","https").contains(base.getScheme()) || base.getHost()==null || base.getUserInfo()!=null || base.getQuery()!=null)
            throw new IllegalStateException("Problem base URL must be a fixed trusted HTTP(S) origin");
        if(!environment.acceptsProfiles(org.springframework.core.env.Profiles.of("local","test")) && !"https".equals(base.getScheme()))
            throw new IllegalStateException("Problem machine calls require HTTPS outside local/test");
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofMillis(settings.problemConnectTimeoutMs())).build());
        factory.setReadTimeout(Duration.ofMillis(settings.problemReadTimeoutMs()));
        client=RestClient.builder().baseUrl(settings.problemBaseUrl()).requestFactory(factory).build();
    }
    public Metadata resolve(String problemId) {
        if(settings.problemServiceToken()==null || settings.problemServiceToken().isBlank()) throw unavailable();
        try {
            Metadata result=client.get().uri(builder -> builder.pathSegment("internal","v1","problems",problemId,"submission-metadata").build())
                    .header(HttpHeaders.AUTHORIZATION,"Bearer "+settings.problemServiceToken())
                    .headers(headers -> { String id=org.slf4j.MDC.get("requestId");if(id!=null) headers.set("X-Request-ID",id); })
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((request,response) -> {
                        if(response.getStatusCode().value()==404 || response.getStatusCode().value()==400)
                            throw new ApiException(404,"PROBLEM_NOT_FOUND","Published problem not available");
                        if(!response.getStatusCode().is2xxSuccessful()) throw unavailable();
                        byte[] bytes=response.getBody().readNBytes(32769);if(bytes.length>32768) throw unavailable();
                        var envelope=mapper.readValue(bytes,new TypeReference<ApiResponse<Metadata>>(){});
                        if(!envelope.success() || envelope.data()==null) throw unavailable();return envelope.data();
                    });
            if(result==null || !problemId.equals(result.problemId()) || result.problemVersion()<1 || result.difficulty()==null
                    || result.skillIds()==null || result.skillIds().isEmpty() || result.skillIds().size()>10
                    || new HashSet<>(result.skillIds()).size()!=result.skillIds().size()
                    || result.skillIds().stream().anyMatch(skill -> skill==null || !skill.matches("[a-z0-9]+(?:-[a-z0-9]+)*"))
                    || result.languages()==null || result.languages().isEmpty() || result.languages().stream().anyMatch(Objects::isNull)
                    || new HashSet<>(result.languages()).size()!=result.languages().size()
                    || result.timeLimitMs()<100 || result.timeLimitMs()>10000 || result.memoryLimitMb()<32 || result.memoryLimitMb()>1024) throw unavailable();
            return result;
        } catch(ApiException safe) { throw safe; }
        catch(Exception failure) { throw unavailable(); }
    }
    private static ApiException unavailable() { return new ApiException(503,"PROBLEM_SERVICE_UNAVAILABLE","Published metadata temporarily unavailable"); }
}
