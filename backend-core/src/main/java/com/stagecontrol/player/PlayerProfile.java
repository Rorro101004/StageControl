package com.stagecontrol.player;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Global competitive profile persisted in {@code player_profiles}.
 */
@Entity
@Table(name = "player_profiles")
public class PlayerProfile {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "country_code", length = 2)
    private String countryCode;

    @Column(name = "team_tag", length = 30)
    private String teamTag;

    @Column(length = 500)
    private String bio;

    @Column(name = "avatar_object_key", length = 255)
    private String avatarObjectKey;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PlayerProfile() {
    }

    public PlayerProfile(UUID userId) {
        this.userId = userId;
    }

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public UUID getUserId() {
        return userId;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public void setCountryCode(String countryCode) {
        this.countryCode = countryCode;
    }

    public String getTeamTag() {
        return teamTag;
    }

    public void setTeamTag(String teamTag) {
        this.teamTag = teamTag;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public String getAvatarObjectKey() {
        return avatarObjectKey;
    }

    public void setAvatarObjectKey(String avatarObjectKey) {
        this.avatarObjectKey = avatarObjectKey;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
