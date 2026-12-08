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
 * Tenant-scoped tournament persisted in {@code tournaments}.
 */
@Entity
@Table(name = "tournaments")
public class Tournament {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "game_id", nullable = false)
    private UUID gameId;

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "bracket_format", nullable = false, length = 30)
    private BracketFormat bracketFormat;

    @Column(name = "best_of", nullable = false)
    private short bestOf;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TournamentStatus status;

    @Column(name = "starts_at")
    private Instant startsAt;

    @Column(name = "stream_embed_url", length = 500)
    private String streamEmbedUrl;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Tournament() {
    }

    public Tournament(
            UUID id,
            UUID organizationId,
            UUID gameId,
            String name,
            BracketFormat bracketFormat,
            short bestOf,
            TournamentStatus status,
            Instant startsAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.gameId = gameId;
        this.name = name;
        this.bracketFormat = bracketFormat;
        this.bestOf = bestOf;
        this.status = status;
        this.startsAt = startsAt;
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getGameId() {
        return gameId;
    }

    public String getName() {
        return name;
    }

    public BracketFormat getBracketFormat() {
        return bracketFormat;
    }

    public short getBestOf() {
        return bestOf;
    }

    public TournamentStatus getStatus() {
        return status;
    }

    public void setStatus(TournamentStatus status) {
        this.status = status;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public String getStreamEmbedUrl() {
        return streamEmbedUrl;
    }

    public void setStreamEmbedUrl(String streamEmbedUrl) {
        this.streamEmbedUrl = streamEmbedUrl;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
