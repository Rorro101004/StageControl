package com.stagecontrol.events;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.stagecontrol.tournament.MatchSet;
import com.stagecontrol.tournament.Tournament;
import java.time.Instant;
import java.util.UUID;

/**
 * Lightweight Pub/Sub notification emitted after transaction commit when a bracket updates.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record BracketLiveEvent(
        String eventType,
        UUID organizationId,
        UUID tournamentId,
        UUID setId,
        Instant occurredAt
) {

    public static String channelFor(UUID organizationId, UUID tournamentId) {
        return "sc:pubsub:org:" + organizationId + ":tournament:" + tournamentId;
    }

    public static BracketLiveEvent tournamentStarted(Tournament tournament) {
        return new BracketLiveEvent(
                "TOURNAMENT_STARTED",
                tournament.getOrganizationId(),
                tournament.getId(),
                null,
                Instant.now()
        );
    }

    public static BracketLiveEvent matchCompleted(Tournament tournament, MatchSet matchSet) {
        return new BracketLiveEvent(
                "MATCH_COMPLETED",
                tournament.getOrganizationId(),
                tournament.getId(),
                matchSet.getId(),
                matchSet.getCompletedAt() != null ? matchSet.getCompletedAt() : Instant.now()
        );
    }
}
