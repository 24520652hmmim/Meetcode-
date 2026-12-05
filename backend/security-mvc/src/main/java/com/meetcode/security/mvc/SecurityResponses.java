package com.meetcode.security.mvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.common.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

public final class SecurityResponses {
    private final ObjectMapper mapper;
    public SecurityResponses(ObjectMapper mapper) { this.mapper = mapper; }

    public void write(HttpServletRequest request, HttpServletResponse response,
                      int status, String code, String message) throws IOException {
        Object existing = request.getAttribute(CorrelationIds.HEADER);
        UUID id = existing instanceof UUID value ? value
                : CorrelationIds.resolve(request.getHeader(CorrelationIds.HEADER));
        response.setStatus(status);
        if (status == 401) response.setHeader("WWW-Authenticate", "Bearer");
        response.setHeader(CorrelationIds.HEADER, id.toString());
        response.setHeader("Cache-Control", "no-store");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), ApiResponse.failure(code, message, List.of(), id));
    }
}
