package com.stagecontrol.catalog;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Data access for global {@link Game} catalog entries.
 */
public interface GameRepository extends JpaRepository<Game, UUID> {

    List<Game> findAllByActiveTrueOrderByNameAsc();
}
