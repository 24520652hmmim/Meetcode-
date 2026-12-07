package com.meetcode.evaluation.messaging;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class ConfirmedPublisher implements AutoCloseable {
    private final RabbitTemplate rabbit;
    private final ThreadPoolExecutor publications;
    private final int timeoutMs;

    public ConfirmedPublisher(RabbitTemplate rabbit, int concurrency, int timeoutMs) {
        this.rabbit = rabbit;
        this.timeoutMs = timeoutMs;
        rabbit.setMandatory(true);
        publications = new ThreadPoolExecutor(concurrency, concurrency, 0, TimeUnit.MILLISECONDS,
                new SynchronousQueue<>(), Thread.ofPlatform().daemon(true).name("judge-publish-", 0).factory());
    }

    public boolean send(String exchange, String routing, Message message) throws InterruptedException {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (once(exchange, routing, message)) return true;
            if (attempt == 0) Thread.sleep(150);
        }
        return false;
    }

    private boolean once(String exchange, String routing, Message message) throws InterruptedException {
        try {
            var pending = publications.submit(() -> {
                var correlation = new CorrelationData(UUID.randomUUID().toString());
                rabbit.send(exchange, routing, message, correlation);
                var confirm = correlation.getFuture().get(timeoutMs, TimeUnit.MILLISECONDS);
                // Spring AMQP populates the return before completing the correlated confirm.
                return confirm.isAck() && correlation.getReturned() == null;
            });
            try {
                return pending.get(timeoutMs, TimeUnit.MILLISECONDS);
            } finally {
                pending.cancel(true);
            }
        } catch (ExecutionException | TimeoutException | java.util.concurrent.RejectedExecutionException unavailable) {
            return false;
        }
    }

    @Override public void close() { publications.shutdownNow(); }
}
