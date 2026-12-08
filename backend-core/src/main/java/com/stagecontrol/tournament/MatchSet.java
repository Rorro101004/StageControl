package com.stagecontrol.tournament;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Bracket node / match set persisted in {@code match_sets}.
 */
@Entity
@Table(name = "match_sets")
public class MatchSet {

    @Id
    private UUID id;

    @Column(name = "tournament_id", nullable = false)
    private UUID tournamentId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "bracket_side", nullable = false, length = 20)
    private BracketSide bracketSide;

    @Column(name = "round_number", nullable = false)
    private int roundNumber;

    @Column(name = "match_number", nullable = false)
    private int matchNumber;

    @Column(name = "player1_user_id")
    private UUID player1UserId;

    @Column(name = "player2_user_id")
    private UUID player2UserId;

    @Column(name = "player1_score", nullable = false)
    private short player1Score;

    @Column(name = "player2_score", nullable = false)
    private short player2Score;

    @Column(name = "winner_user_id")
    private UUID winnerUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MatchSetStatus status;

    @Column(name = "next_winner_set_id")
    private UUID nextWinnerSetId;

    @Column(name = "next_winner_slot")
    private Short nextWinnerSlot;

    @Column(name = "next_loser_set_id")
    private UUID nextLoserSetId;

    @Column(name = "next_loser_slot")
    private Short nextLoserSlot;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected MatchSet() {
    }

    public MatchSet(
            UUID id,
            UUID tournamentId,
            UUID organizationId,
            BracketSide bracketSide,
            int roundNumber,
            int matchNumber,
            UUID nextWinnerSetId,
            Short nextWinnerSlot) {
        this.id = id;
        this.tournamentId = tournamentId;
        this.organizationId = organizationId;
        this.bracketSide = bracketSide;
        this.roundNumber = roundNumber;
        this.matchNumber = matchNumber;
        this.status = MatchSetStatus.PENDING;
        this.nextWinnerSetId = nextWinnerSetId;
        this.nextWinnerSlot = nextWinnerSlot;
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.status == null) {
            this.status = MatchSetStatus.PENDING;
        }
    }

    public void assignPlayerToSlot(short slot, UUID userId) {
        if (slot == 1) {
            this.player1UserId = userId;
        } else if (slot == 2) {
            this.player2UserId = userId;
        } else {
            throw new IllegalArgumentException("Slot must be 1 or 2");
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getTournamentId() {
        return tournamentId;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public BracketSide getBracketSide() {
        return bracketSide;
    }

    public int getRoundNumber() {
        return roundNumber;
    }

    public int getMatchNumber() {
        return matchNumber;
    }

    public UUID getPlayer1UserId() {
        return player1UserId;
    }

    public void setPlayer1UserId(UUID player1UserId) {
        this.player1UserId = player1UserId;
    }

    public UUID getPlayer2UserId() {
        return player2UserId;
    }

    public void setPlayer2UserId(UUID player2UserId) {
        this.player2UserId = player2UserId;
    }

    public short getPlayer1Score() {
        return player1Score;
    }

    public void setPlayer1Score(short player1Score) {
        this.player1Score = player1Score;
    }

    public short getPlayer2Score() {
        return player2Score;
    }

    public void setPlayer2Score(short player2Score) {
        this.player2Score = player2Score;
    }

    public UUID getWinnerUserId() {
        return winnerUserId;
    }

    public void setWinnerUserId(UUID winnerUserId) {
        this.winnerUserId = winnerUserId;
    }

    public MatchSetStatus getStatus() {
        return status;
    }

    public void setStatus(MatchSetStatus status) {
        this.status = status;
    }

    public UUID getNextWinnerSetId() {
        return nextWinnerSetId;
    }

    public Short getNextWinnerSlot() {
        return nextWinnerSlot;
    }

    public UUID getNextLoserSetId() {
        return nextLoserSetId;
    }

    public void setNextLoserSetId(UUID nextLoserSetId) {
        this.nextLoserSetId = nextLoserSetId;
    }

    public Short getNextLoserSlot() {
        return nextLoserSlot;
    }

    public void setNextLoserSlot(Short nextLoserSlot) {
        this.nextLoserSlot = nextLoserSlot;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}
