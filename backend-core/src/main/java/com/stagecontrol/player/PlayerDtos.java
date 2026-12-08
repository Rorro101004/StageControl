package com.stagecontrol.player;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Request and response DTOs for player profiles, character affinities, and directory queries.
 */
public final class PlayerDtos {

    private PlayerDtos() {
    }

    public record UpdateProfileRequest(
            @Size(max = 2) String countryCode,
            @Size(max = 30) String teamTag,
            @Size(max = 500) String bio
    ) {
    }

    public record CharacterAffinityInput(
            @NotNull UUID characterId,
            @NotNull CharacterAffinity affinity
    ) {
    }

    public record UpdatePlayerCharactersRequest(
            @NotNull UUID gameId,
            @NotNull List<@Valid CharacterAffinityInput> characters
    ) {
    }

    public record PlayerCharacterResponse(
            UUID gameId,
            UUID characterId,
            String characterSlug,
            String characterName,
            CharacterAffinity affinity
    ) {
    }

    public record PlayerProfileResponse(
            UUID userId,
            String gamerTag,
            String countryCode,
            String teamTag,
            String bio,
            String avatarUrl,
            Instant updatedAt,
            List<PlayerCharacterResponse> characters
    ) {
    }
}
