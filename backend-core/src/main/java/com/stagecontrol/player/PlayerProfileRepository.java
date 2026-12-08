package com.stagecontrol.player;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Data access for global {@link PlayerProfile} records.
 */
public interface PlayerProfileRepository extends JpaRepository<PlayerProfile, UUID> {
}
