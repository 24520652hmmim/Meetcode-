package com.meetcode.submission.outbox;

import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.submission.integration.messaging.ConfirmedPublisher;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component @ConditionalOnProperty(name="meetcode.submission.relay-enabled",havingValue="true",matchIfMissing=true)
public class OutboxRelay {
    private final OutboxRepository outbox;private final ConfirmedPublisher publisher;
    private final SubmissionSettings settings;private final MeterRegistry metrics;
    public OutboxRelay(OutboxRepository outbox,ConfirmedPublisher publisher,SubmissionSettings settings,MeterRegistry metrics) {
        this.outbox=outbox;this.publisher=publisher;this.settings=settings;this.metrics=metrics;
        metrics.gauge("meetcode.submission.outbox.pending",outbox,value -> value.backlog());
        metrics.gauge("meetcode.submission.outbox.failed",outbox,value -> value.failed());
        metrics.gauge("meetcode.submission.outbox.oldest.seconds",outbox,value -> value.oldestAgeSeconds());
    }
    @Scheduled(fixedDelayString="${meetcode.submission.outbox-poll-ms:500}")
    public void tick() {
        for(int index=0;index<settings.outboxBatchSize();index++) {
            var claim=outbox.claim();if(claim.isEmpty()) return;var row=claim.get();
            var sample=io.micrometer.core.instrument.Timer.start(metrics);
            try { publisher.send(row);outbox.published(row);metrics.counter("meetcode.submission.publish","outcome","confirmed").increment(); }
            catch(Exception failure) {
                outbox.failed(row,"BROKER_DELIVERY_FAILED");metrics.counter("meetcode.submission.publish","outcome","retry").increment();
            } finally { sample.stop(metrics.timer("meetcode.submission.publish.latency")); }
        }
    }
    @Scheduled(fixedDelay=60000) public void cleanupRateWindows() { outbox.cleanRateWindows(); }
}
