package com.stagecontrol.tournament;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant-scoped data access for {@link Tournament} records.
 */
public interface TournamentRepository extends JpaRepository<Tournament, UUID> {

    Optional<Tournament> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<Tournament> findAllByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);
}
