package com.stagecontrol.player;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Data access for {@link PlayerCharacter} affinities.
 */
public interface PlayerCharacterRepository extends JpaRepository<PlayerCharacter, PlayerCharacterId> {

    List<PlayerCharacter> findAllByUserId(UUID userId);

    List<PlayerCharacter> findAllByUserIdIn(Collection<UUID> userIds);

    void deleteAllByUserIdAndGameId(UUID userId, UUID gameId);
}
