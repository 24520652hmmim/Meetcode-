package com.meetcode.submission.security;

import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.security.mvc.SecurityResponses;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

public class SubmissionBodyFilter extends OncePerRequestFilter {
    private final SubmissionSettings settings;private final SecurityResponses errors;
    public SubmissionBodyFilter(SubmissionSettings settings,SecurityResponses errors) { this.settings=settings;this.errors=errors; }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        if(!request.getMethod().equals("POST") || !request.getRequestURI().equals("/api/v1/submissions")) { chain.doFilter(request,response);return; }
        try {
            if(request.getContentType()==null || !MediaType.APPLICATION_JSON.isCompatibleWith(MediaType.parseMediaType(request.getContentType()))) {
                errors.write(request,response,415,"UNSUPPORTED_MEDIA_TYPE","JSON content type required");return;
            }
        } catch(IllegalArgumentException invalid) { errors.write(request,response,415,"UNSUPPORTED_MEDIA_TYPE","JSON content type required");return; }
        if(request.getContentLengthLong()>settings.maxRequestBytes()) { errors.write(request,response,413,"REQUEST_TOO_LARGE","Request exceeds configured byte limit");return; }
        byte[] bytes=request.getInputStream().readNBytes(settings.maxRequestBytes()+1);
        if(bytes.length>settings.maxRequestBytes()) { errors.write(request,response,413,"REQUEST_TOO_LARGE","Request exceeds configured byte limit");return; }
        HttpServletRequest wrapper=new HttpServletRequestWrapper(request) {
            @Override public ServletInputStream getInputStream() {
                var input=new ByteArrayInputStream(bytes);
                return new ServletInputStream() {
                    public int read() { return input.read(); }
                    public boolean isFinished() { return input.available()==0; }
                    public boolean isReady() { return true; }
                    public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException("Synchronous bounded input only"); }
                };
            }
            @Override public BufferedReader getReader() { return new BufferedReader(new InputStreamReader(getInputStream(),java.nio.charset.StandardCharsets.UTF_8)); }
        };
        chain.doFilter(wrapper,response);
    }
}
