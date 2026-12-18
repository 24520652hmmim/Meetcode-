package com.meetcode.submission.integration.problem;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.common.ApiResponse;
import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.submission.domain.SubmissionTypes.*;
import com.meetcode.submission.dto.SubmissionDtos.Metadata;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProblemMetadataClientTest {
    @Test void fixedOriginScopedCredentialAndTypedPinnedMetadata() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var mapper=new ObjectMapper().findAndRegisterModules();String id=UUID.randomUUID().toString();
        server.createContext("/internal/v1/problems/"+id+"/submission-metadata",request -> {
            if(!"Bearer synthetic-caller".equals(request.getRequestHeaders().getFirst("Authorization"))) {
                request.sendResponseHeaders(401,-1);request.close();return;
            }
            var bytes=mapper.writeValueAsBytes(ApiResponse.ok(new Metadata(id,7,Difficulty.HARD,List.of("math"),List.of(Language.JAVA),2000,512),UUID.randomUUID()));
            request.getResponseHeaders().add("Content-Type","application/json");request.sendResponseHeaders(200,bytes.length);
            request.getResponseBody().write(bytes);request.close();
        });
        server.start();
        try {
            var settings=mock(SubmissionSettings.class);
            when(settings.problemBaseUrl()).thenReturn("http://127.0.0.1:"+server.getAddress().getPort());
            when(settings.problemServiceToken()).thenReturn("synthetic-caller");when(settings.problemConnectTimeoutMs()).thenReturn(1000);when(settings.problemReadTimeoutMs()).thenReturn(2000);
            var environment=new MockEnvironment();environment.setActiveProfiles("test");
            var client=new ProblemMetadataClient(settings,mapper,environment);
            assertThat(client.resolve(id).problemVersion()).isEqualTo(7);
            assertThat(client.resolve(id).skillIds()).containsExactly("math");
        } finally { server.stop(0); }
    }
}
