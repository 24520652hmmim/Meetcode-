package com.meetcode.evaluation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.util.Objects;
import java.util.Set;

@ConfigurationProperties("evaluation")
public record EvaluationSettings(
        boolean isolatedHost, URI dockerHost, String dockerCertPath, String sandboxNamespace,
        URI submissionBaseUrl, URI problemBaseUrl, String submissionServiceToken, String problemServiceToken,
        String pythonImage, String cppImage, String javaImage,
        int connectTimeoutMs, int readTimeoutMs, int dockerActionTimeoutMs, int compileTimeoutMs,
        int maxConcurrentJobs, int hostBudgetMb, int hostCpuBudget, int maxEventBytes, int maxJobDurationMs,
        int confirmTimeoutMs, int orphanGraceSeconds, boolean allowLocalHttp) {

    public EvaluationSettings {
        require(isolatedHost, "isolated-host");
        require(dockerHost != null && dockerHost.getUserInfo() == null && dockerHost.getRawQuery() == null
                && dockerHost.getFragment() == null, "docker-host");
        boolean unix = "unix".equals(dockerHost.getScheme()) && dockerHost.getAuthority() == null
                && dockerHost.getPath() != null && dockerHost.getPath().matches("/[a-zA-Z0-9_./-]+[.]sock");
        boolean tls = "tcp".equals(dockerHost.getScheme()) && dockerHost.getHost() != null
                && dockerHost.getPort() > 0 && Set.of("", "/").contains(dockerHost.getPath())
                && dockerCertPath != null && dockerCertPath.startsWith("/");
        require(unix || tls, "docker-host");
        require(sandboxNamespace != null && sandboxNamespace.matches("[a-z0-9][a-z0-9-]{2,23}"), "sandbox-namespace");
        privateBase(submissionBaseUrl, allowLocalHttp, "submission-base-url");
        privateBase(problemBaseUrl, allowLocalHttp, "problem-base-url");
        require(token(submissionServiceToken) && token(problemServiceToken)
                && !Objects.equals(submissionServiceToken, problemServiceToken), "machine credentials");
        require(image(pythonImage) && image(cppImage) && image(javaImage), "runner image IDs");
        require(Set.of(pythonImage, cppImage, javaImage).size() == 3, "distinct runner images");
        require(between(connectTimeoutMs, 100, 5000), "connect-timeout-ms");
        require(between(readTimeoutMs, connectTimeoutMs, 10000), "read-timeout-ms");
        require(between(dockerActionTimeoutMs, 500, 10000), "docker-action-timeout-ms");
        require(between(compileTimeoutMs, 1000, 30000), "compile-timeout-ms");
        require(between(maxConcurrentJobs, 1, 8), "max-concurrent-jobs");
        require(hostBudgetMb >= maxConcurrentJobs * 1152 && hostCpuBudget >= maxConcurrentJobs, "host budget");
        require(between(maxEventBytes, 1024, 262144), "max-event-bytes");
        require(between(maxJobDurationMs, 10000, 600000), "max-job-duration-ms");
        require(between(confirmTimeoutMs, 500, 10000), "confirm-timeout-ms");
        require(between(orphanGraceSeconds, maxJobDurationMs / 1000 + 120, 86400), "orphan-grace-seconds");
    }

    private static boolean between(int value, int min, int max) { return value >= min && value <= max; }

    private static boolean token(String value) { return value != null && value.matches("[A-Za-z0-9._~+/=-]{32,512}"); }

    private static boolean image(String value) { return value != null && value.matches("sha256:[a-f0-9]{64}"); }

    private static void privateBase(URI uri, boolean allowLocalHttp, String setting) {
        require(uri != null && uri.getHost() != null && uri.getUserInfo() == null && uri.getRawQuery() == null
                && uri.getFragment() == null && Set.of("", "/").contains(uri.getPath())
                && ("https".equals(uri.getScheme()) || allowLocalHttp && "http".equals(uri.getScheme())), setting);
    }

    private static void require(boolean condition, String setting) {
        if (!condition) throw new IllegalArgumentException("Invalid evaluation configuration: " + setting);
    }

    @Override public String toString() { return "EvaluationSettings[redacted]"; }
}
