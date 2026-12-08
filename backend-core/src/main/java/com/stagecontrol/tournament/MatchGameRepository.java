package com.stagecontrol.tournament;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Data access for individual {@link MatchGame} rows within a set.
 */
public interface MatchGameRepository extends JpaRepository<MatchGame, UUID> {

    List<MatchGame> findAllBySetIdOrderByGameNumberAsc(UUID setId);
}
