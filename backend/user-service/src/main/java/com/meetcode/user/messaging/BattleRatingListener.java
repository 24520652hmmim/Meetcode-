package com.meetcode.user.messaging;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.user.service.BattleRatingService;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.core.Message;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Component
@ConditionalOnProperty(prefix = "meetcode.rating", name = "enabled", havingValue = "true")
public class BattleRatingListener {
    private static final String KEY = "battle.finalized.v1";
    private static final Set<String> UNRATED = Set.of("ROOM_EXPIRED", "ROOM_CANCELLED", "UNRESOLVED");
    private static final Set<String> DECISIVE = Set.of("ACCEPTED", "FORFEIT");

    private record Event(int schemaVersion, UUID eventId, UUID battleId, String state, UUID winnerId,
                         String reason, Instant finishedAt, List<UUID> participantIds) {}

    private final ObjectMapper json;
    private final BattleRatingService ratings;

    public BattleRatingListener(ObjectMapper json, BattleRatingService ratings) {
        this.json = json;
        this.ratings = ratings;
    }

    @RabbitListener(queues = "user.rating.v1", containerFactory = "ratingListenerFactory")
    public void consume(Message message, Channel channel) throws IOException {
        var properties = message.getMessageProperties();
        if (message.getBody().length > 4096 || !"application/json".equals(properties.getContentType())
                || !"battle.events".equals(properties.getReceivedExchange()) || !KEY.equals(properties.getReceivedRoutingKey())
                || !KEY.equals(properties.getType())) throw invalid();

        Event event;
        try {
            event = json.readerFor(Event.class).without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .readValue(message.getBody());
        } catch (IOException malformed) { throw invalid(); }
        if (event == null || event.schemaVersion() != 1 || event.eventId() == null || event.battleId() == null
                || !event.eventId().toString().equals(properties.getMessageId()) || event.finishedAt() == null
                || event.reason() == null) throw invalid();

        if ("CANCELLED".equals(event.state()) && UNRATED.contains(event.reason()) && event.winnerId() == null) {
            channel.basicAck(properties.getDeliveryTag(), false);
            return;
        }
        var participants = event.participantIds();
        boolean draw = "DRAW".equals(event.reason());
        if (!"FINISHED".equals(event.state()) || participants == null || participants.size() != 2
                || participants.stream().anyMatch(java.util.Objects::isNull) || participants.getFirst().equals(participants.getLast())
                || (draw ? event.winnerId() != null : !DECISIVE.contains(event.reason()) || event.winnerId() == null
                        || !participants.contains(event.winnerId()))) {
            throw invalid();
        }
        var ordered = participants.stream().sorted().toList();
        try {
            ratings.apply(new BattleRatingService.Result(event.eventId(), event.battleId(), ordered.getFirst(), ordered.getLast(),
                    event.winnerId(), event.reason(), event.finishedAt()));
        } catch (IllegalArgumentException inconsistent) { throw invalid(); }
        channel.basicAck(properties.getDeliveryTag(), false);
    }

    private static AmqpRejectAndDontRequeueException invalid() {
        return new AmqpRejectAndDontRequeueException("Invalid battle rating event", true, null);
    }
}
