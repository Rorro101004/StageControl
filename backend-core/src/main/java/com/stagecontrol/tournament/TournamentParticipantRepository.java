package com.stagecontrol.tournament;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant-scoped data access for {@link TournamentParticipant} records.
 */
public interface TournamentParticipantRepository extends JpaRepository<TournamentParticipant, UUID> {

    boolean existsByTournamentIdAndOrganizationIdAndUserId(UUID tournamentId, UUID organizationId, UUID userId);

    Optional<TournamentParticipant> findByTournamentIdAndOrganizationIdAndUserId(
            UUID tournamentId, UUID organizationId, UUID userId);

    List<TournamentParticipant> findAllByTournamentIdAndOrganizationIdOrderByRegisteredAtAsc(
            UUID tournamentId, UUID organizationId);

    List<TournamentParticipant> findAllByTournamentIdAndOrganizationIdAndCheckedInTrueOrderByRegisteredAtAsc(
            UUID tournamentId, UUID organizationId);
}
