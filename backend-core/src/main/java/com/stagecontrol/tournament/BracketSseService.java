package com.stagecontrol.tournament;

import com.stagecontrol.common.NotFoundException;
import com.stagecontrol.events.BracketLiveEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.UUID;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Bridges Redis Pub/Sub bracket notifications to browser {@link SseEmitter} subscribers.
 */
@Service
public class BracketSseService {

    private static final long SSE_TIMEOUT_MS = 300_000L;

    private final TournamentRepository tournamentRepository;
    private final RedisMessageListenerContainer listenerContainer;
    private final ConcurrentHashMap<String, ChannelSubscription> subscriptions = new ConcurrentHashMap<>();

    public BracketSseService(
            TournamentRepository tournamentRepository,
            RedisMessageListenerContainer listenerContainer) {
        this.tournamentRepository = tournamentRepository;
        this.listenerContainer = listenerContainer;
    }

    public SseEmitter subscribe(UUID tournamentId) {
        Tournament tournament = tournamentRepository.findById(tournamentId)
                .orElseThrow(() -> new NotFoundException("Tournament not found"));
        String channel = BracketLiveEvent.channelFor(tournament.getOrganizationId(), tournament.getId());

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        emitter.onCompletion(() -> removeEmitter(channel, emitter));
        emitter.onTimeout(() -> removeEmitter(channel, emitter));
        emitter.onError(ex -> removeEmitter(channel, emitter));

        subscriptions.compute(channel, (key, existing) -> {
            ChannelSubscription sub = existing != null ? existing : createSubscription(key);
            sub.emitters().add(emitter);
            return sub;
        });

        try {
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data("{\"tournament_id\":\"" + tournamentId + "\"}", MediaType.APPLICATION_JSON));
        } catch (IOException ex) {
            removeEmitter(channel, emitter);
            emitter.completeWithError(ex);
        }

        return emitter;
    }

    private ChannelSubscription createSubscription(String channel) {
        CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();
        MessageListener listener = (message, pattern) -> {
            String payload = new String(message.getBody(), StandardCharsets.UTF_8);
            broadcast(channel, emitters, payload);
        };
        listenerContainer.addMessageListener(listener, ChannelTopic.of(channel));
        return new ChannelSubscription(emitters, listener);
    }

    private void broadcast(String channel, List<SseEmitter> emitters, String payload) {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name("bracket-update")
                        .data(payload, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException ex) {
                removeEmitter(channel, emitter);
            }
        }
    }

    private void removeEmitter(String channel, SseEmitter emitter) {
        subscriptions.computeIfPresent(channel, (key, sub) -> {
            sub.emitters().remove(emitter);
            if (sub.emitters().isEmpty()) {
                listenerContainer.removeMessageListener(sub.listener());
                return null;
            }
            return sub;
        });
    }

    private record ChannelSubscription(CopyOnWriteArrayList<SseEmitter> emitters, MessageListener listener) {
    }
}
