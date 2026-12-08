package com.stagecontrol.tournament;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Individual game within a {@link MatchSet}, persisted in {@code match_games}.
 */
@Entity
@Table(name = "match_games")
public class MatchGame {

    @Id
    private UUID id;

    @Column(name = "set_id", nullable = false)
    private UUID setId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "game_number", nullable = false)
    private short gameNumber;

    @Column(name = "p1_character_id", nullable = false)
    private UUID p1CharacterId;

    @Column(name = "p2_character_id", nullable = false)
    private UUID p2CharacterId;

    @Column(name = "winner_user_id", nullable = false)
    private UUID winnerUserId;

    protected MatchGame() {
    }

    public MatchGame(
            UUID id,
            UUID setId,
            UUID organizationId,
            short gameNumber,
            UUID p1CharacterId,
            UUID p2CharacterId,
            UUID winnerUserId) {
        this.id = id;
        this.setId = setId;
        this.organizationId = organizationId;
        this.gameNumber = gameNumber;
        this.p1CharacterId = p1CharacterId;
        this.p2CharacterId = p2CharacterId;
        this.winnerUserId = winnerUserId;
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getSetId() {
        return setId;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public short getGameNumber() {
        return gameNumber;
    }

    public UUID getP1CharacterId() {
        return p1CharacterId;
    }

    public UUID getP2CharacterId() {
        return p2CharacterId;
    }

    public UUID getWinnerUserId() {
        return winnerUserId;
    }
}
