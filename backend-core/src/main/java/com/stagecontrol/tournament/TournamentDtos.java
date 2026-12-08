package com.stagecontrol.tournament;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Request and response DTOs for tournament, participant, and match endpoints.
 */
public final class TournamentDtos {

    private TournamentDtos() {
    }

    public record CreateTournamentRequest(
            @NotNull UUID gameId,
            @NotBlank @Size(min = 2, max = 150) String name,
            BracketFormat bracketFormat,
            Short bestOf,
            Instant startsAt,
            @Size(max = 500) String streamEmbedUrl
    ) {
    }

    public record UpdateStreamUrlRequest(
            @Size(max = 500) String streamEmbedUrl
    ) {
    }

    public record CheckInRequest(Integer seedNumber) {
    }

    public record GameResultInput(
            @NotNull UUID p1CharacterId,
            @NotNull UUID p2CharacterId,
            @NotNull UUID winnerUserId
    ) {
    }

    public record ReportMatchResultRequest(
            @NotEmpty List<@Valid GameResultInput> games
    ) {
    }

    public record TournamentResponse(
            UUID id,
            UUID organizationId,
            UUID gameId,
            String name,
            BracketFormat bracketFormat,
            short bestOf,
            TournamentStatus status,
            Instant startsAt,
            String streamEmbedUrl,
            Instant createdAt
    ) {
        public static TournamentResponse from(Tournament t) {
            return new TournamentResponse(
                    t.getId(),
                    t.getOrganizationId(),
                    t.getGameId(),
                    t.getName(),
                    t.getBracketFormat(),
                    t.getBestOf(),
                    t.getStatus(),
                    t.getStartsAt(),
                    t.getStreamEmbedUrl(),
                    t.getCreatedAt()
            );
        }
    }

    public record ParticipantResponse(
            UUID id,
            UUID tournamentId,
            UUID organizationId,
            UUID userId,
            Integer seedNumber,
            boolean checkedIn,
            Instant registeredAt
    ) {
        public static ParticipantResponse from(TournamentParticipant p) {
            return new ParticipantResponse(
                    p.getId(),
                    p.getTournamentId(),
                    p.getOrganizationId(),
                    p.getUserId(),
                    p.getSeedNumber(),
                    p.isCheckedIn(),
                    p.getRegisteredAt()
            );
        }
    }

    public record MatchGameResponse(
            UUID id,
            short gameNumber,
            UUID p1CharacterId,
            UUID p2CharacterId,
            UUID winnerUserId
    ) {
        public static MatchGameResponse from(MatchGame g) {
            return new MatchGameResponse(
                    g.getId(),
                    g.getGameNumber(),
                    g.getP1CharacterId(),
                    g.getP2CharacterId(),
                    g.getWinnerUserId()
            );
        }
    }

    public record MatchSetResponse(
            UUID id,
            UUID tournamentId,
            UUID organizationId,
            BracketSide bracketSide,
            int roundNumber,
            int matchNumber,
            UUID player1UserId,
            UUID player2UserId,
            short player1Score,
            short player2Score,
            UUID winnerUserId,
            MatchSetStatus status,
            UUID nextWinnerSetId,
            Short nextWinnerSlot,
            UUID nextLoserSetId,
            Short nextLoserSlot,
            Instant completedAt,
            List<MatchGameResponse> games
    ) {
        public static MatchSetResponse from(MatchSet s, List<MatchGame> games) {
            return new MatchSetResponse(
                    s.getId(),
                    s.getTournamentId(),
                    s.getOrganizationId(),
                    s.getBracketSide(),
                    s.getRoundNumber(),
                    s.getMatchNumber(),
                    s.getPlayer1UserId(),
                    s.getPlayer2UserId(),
                    s.getPlayer1Score(),
                    s.getPlayer2Score(),
                    s.getWinnerUserId(),
                    s.getStatus(),
                    s.getNextWinnerSetId(),
                    s.getNextWinnerSlot(),
                    s.getNextLoserSetId(),
                    s.getNextLoserSlot(),
                    s.getCompletedAt(),
                    games.stream().map(MatchGameResponse::from).toList()
            );
        }
    }
}
