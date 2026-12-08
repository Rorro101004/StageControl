package com.stagecontrol.player;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Player-character affinity persisted in {@code player_characters}.
 */
@Entity
@Table(name = "player_characters")
@IdClass(PlayerCharacterId.class)
public class PlayerCharacter {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(name = "game_id")
    private UUID gameId;

    @Id
    @Column(name = "character_id")
    private UUID characterId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CharacterAffinity affinity;

    protected PlayerCharacter() {
    }

    public PlayerCharacter(UUID userId, UUID gameId, UUID characterId, CharacterAffinity affinity) {
        this.userId = userId;
        this.gameId = gameId;
        this.characterId = characterId;
        this.affinity = affinity;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getGameId() {
        return gameId;
    }

    public UUID getCharacterId() {
        return characterId;
    }

    public CharacterAffinity getAffinity() {
        return affinity;
    }
}
