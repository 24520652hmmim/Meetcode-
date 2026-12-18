package com.meetcode.submission.config;

import com.meetcode.submission.outbox.OutboxRepository;
import org.springframework.boot.actuate.health.*;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods=false)
public class OutboxHealthConfiguration {
    @Bean(name="outboxDeliveryHealthIndicator")
    HealthIndicator outboxDeliveryHealthIndicator(OutboxRepository outbox,SubmissionSettings settings) {
        return () -> {
            try {
                return outbox.failed()>0 || outbox.oldestAgeSeconds()>settings.outboxMaxAgeSeconds() || !settings.relayEnabled()
                        ? Health.down().build() : Health.up().build();
            } catch(Exception unavailable) { return Health.down().build(); }
        };
    }
}
