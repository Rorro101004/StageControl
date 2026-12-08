package com.stagecontrol.player;

import java.io.Serializable;
import java.util.UUID;

/**
 * Composite primary key for {@link PlayerCharacter}.
 */
public record PlayerCharacterId(UUID userId, UUID gameId, UUID characterId) implements Serializable {
}
