package com.stagecontrol.identity;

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
 * Global user identity persisted in {@code users}.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "gamer_tag", nullable = false, unique = true, length = 50)
    private String gamerTag;

    @Enumerated(EnumType.STRING)
    @Column(name = "platform_role", nullable = false, length = 20)
    private PlatformRole platformRole = PlatformRole.USER;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected User() {
    }

    public User(UUID id, String email, String passwordHash, String gamerTag, PlatformRole platformRole) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.gamerTag = gamerTag;
        this.platformRole = platformRole;
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.platformRole == null) {
            this.platformRole = PlatformRole.USER;
        }
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getGamerTag() {
        return gamerTag;
    }

    public PlatformRole getPlatformRole() {
        return platformRole;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
