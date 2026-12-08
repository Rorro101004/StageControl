package com.stagecontrol.tournament;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Player registration within a {@link Tournament}, persisted in {@code tournament_participants}.
 */
@Entity
@Table(name = "tournament_participants")
public class TournamentParticipant {

    @Id
    private UUID id;

    @Column(name = "tournament_id", nullable = false)
    private UUID tournamentId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "seed_number")
    private Integer seedNumber;

    @Column(name = "checked_in", nullable = false)
    private boolean checkedIn;

    @Column(name = "registered_at", nullable = false, updatable = false)
    private Instant registeredAt;

    protected TournamentParticipant() {
    }

    public TournamentParticipant(
            UUID id,
            UUID tournamentId,
            UUID organizationId,
            UUID userId,
            Integer seedNumber,
            boolean checkedIn) {
        this.id = id;
        this.tournamentId = tournamentId;
        this.organizationId = organizationId;
        this.userId = userId;
        this.seedNumber = seedNumber;
        this.checkedIn = checkedIn;
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.registeredAt == null) {
            this.registeredAt = Instant.now();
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

    public UUID getUserId() {
        return userId;
    }

    public Integer getSeedNumber() {
        return seedNumber;
    }

    public void setSeedNumber(Integer seedNumber) {
        this.seedNumber = seedNumber;
    }

    public boolean isCheckedIn() {
        return checkedIn;
    }

    public void setCheckedIn(boolean checkedIn) {
        this.checkedIn = checkedIn;
    }

    public Instant getRegisteredAt() {
        return registeredAt;
    }
}
