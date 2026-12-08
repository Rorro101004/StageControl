package com.stagecontrol.tournament;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant-scoped data access for {@link MatchSet} bracket nodes.
 */
public interface MatchSetRepository extends JpaRepository<MatchSet, UUID> {

    Optional<MatchSet> findByIdAndTournamentIdAndOrganizationId(UUID id, UUID tournamentId, UUID organizationId);

    List<MatchSet> findAllByTournamentIdAndOrganizationIdOrderByRoundNumberAscMatchNumberAsc(
            UUID tournamentId, UUID organizationId);
}
