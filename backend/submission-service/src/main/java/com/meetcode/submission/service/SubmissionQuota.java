package com.meetcode.submission.service;

import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.submission.exception.ApiException;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class SubmissionQuota {
    public static class Exceeded extends ApiException {
        private final long retryAfter;
        Exceeded(long retryAfter) { super(429,"RATE_LIMITED","Submission quota exceeded");this.retryAfter=retryAfter; }
        public long retryAfter() { return retryAfter; }
    }
    private final JdbcTemplate jdbc;private final SubmissionSettings settings;
    public SubmissionQuota(JdbcTemplate jdbc,SubmissionSettings settings) { this.jdbc=jdbc;this.settings=settings; }
    public void consume(UUID user) {
        var accepted=jdbc.queryForList("INSERT INTO app.submission_rate_limits AS limits(user_id,window_start,accepted_count) VALUES(?,to_timestamp(floor(extract(epoch from clock_timestamp())/?)*?),1) ON CONFLICT(user_id,window_start) DO UPDATE SET accepted_count=limits.accepted_count+1 WHERE limits.accepted_count<? RETURNING window_start",
                user,settings.rateWindowSeconds(),settings.rateWindowSeconds(),settings.rateLimit());
        if(accepted.isEmpty()) {
            Long retry=jdbc.queryForObject("SELECT greatest(1,ceil((floor(extract(epoch from clock_timestamp())/?)+1)*?-extract(epoch from clock_timestamp())))::bigint",Long.class,settings.rateWindowSeconds(),settings.rateWindowSeconds());
            throw new Exceeded(retry==null?settings.rateWindowSeconds():retry);
        }
    }
}
