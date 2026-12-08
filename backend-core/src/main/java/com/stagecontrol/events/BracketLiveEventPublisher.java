package com.stagecontrol.events;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Publishes {@link BracketLiveEvent} payloads to Redis Pub/Sub only after DB commit.
 */
@Component
public class BracketLiveEventPublisher {

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public BracketLiveEventPublisher(
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBracketLiveEvent(BracketLiveEvent event) {
        String json;
        try {
            json = objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize BracketLiveEvent for " + event.tournamentId(), ex);
        }
        String channel = BracketLiveEvent.channelFor(event.organizationId(), event.tournamentId());
        stringRedisTemplate.convertAndSend(channel, json);
    }
}
