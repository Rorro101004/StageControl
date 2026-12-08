package com.stagecontrol.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Playable fighter belonging to a {@link Game}, persisted in {@code characters}.
 */
@Entity
@Table(name = "characters")
public class GameCharacter {

    @Id
    private UUID id;

    @Column(name = "game_id", nullable = false)
    private UUID gameId;

    @Column(nullable = false, length = 50)
    private String slug;

    @Column(nullable = false, length = 80)
    private String name;

    protected GameCharacter() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getGameId() {
        return gameId;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }
}
