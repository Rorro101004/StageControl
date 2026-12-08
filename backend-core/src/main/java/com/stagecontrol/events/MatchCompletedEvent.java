package com.stagecontrol.events;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.stagecontrol.tournament.BracketSide;
import com.stagecontrol.tournament.MatchGame;
import com.stagecontrol.tournament.MatchSet;
import com.stagecontrol.tournament.Tournament;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Domain event emitted after a {@link MatchSet} finishes, serialized as JSON to {@code sc:stream:match-events}.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record MatchCompletedEvent(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        UUID organizationId,
        Payload payload
) {

    public static final String EVENT_TYPE = "MATCH_COMPLETED";
    public static final int SCHEMA_VERSION = 1;

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Payload(
            UUID setId,
            UUID tournamentId,
            UUID gameId,
            BracketSide bracketSide,
            int roundNumber,
            short bestOf,
            UUID player1UserId,
            UUID player2UserId,
            short player1Score,
            short player2Score,
            UUID winnerUserId,
            Integer player1Seed,
            Integer player2Seed,
            List<GamePayload> games
    ) {
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record GamePayload(
            short gameNumber,
            UUID p1CharacterId,
            UUID p2CharacterId,
            UUID winnerUserId
    ) {
    }

    public static MatchCompletedEvent from(
            Tournament tournament,
            MatchSet matchSet,
            Integer player1Seed,
            Integer player2Seed,
            List<MatchGame> games) {
        List<GamePayload> gamePayloads = games.stream()
                .map(g -> new GamePayload(
                        g.getGameNumber(),
                        g.getP1CharacterId(),
                        g.getP2CharacterId(),
                        g.getWinnerUserId()))
                .toList();

        Payload payload = new Payload(
                matchSet.getId(),
                tournament.getId(),
                tournament.getGameId(),
                matchSet.getBracketSide(),
                matchSet.getRoundNumber(),
                tournament.getBestOf(),
                matchSet.getPlayer1UserId(),
                matchSet.getPlayer2UserId(),
                matchSet.getPlayer1Score(),
                matchSet.getPlayer2Score(),
                matchSet.getWinnerUserId(),
                player1Seed,
                player2Seed,
                gamePayloads
        );

        return new MatchCompletedEvent(
                UUID.randomUUID(),
                EVENT_TYPE,
                SCHEMA_VERSION,
                matchSet.getCompletedAt(),
                tournament.getOrganizationId(),
                payload
        );
    }
}
