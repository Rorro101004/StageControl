package com.stagecontrol.catalog;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Data access for global {@link GameCharacter} entries.
 */
public interface GameCharacterRepository extends JpaRepository<GameCharacter, UUID> {

    List<GameCharacter> findAllByGameIdOrderByNameAsc(UUID gameId);

    long countByGameIdAndIdIn(UUID gameId, Collection<UUID> ids);
}
