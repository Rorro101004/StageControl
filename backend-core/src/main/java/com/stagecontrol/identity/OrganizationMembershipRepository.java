package com.stagecontrol.identity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Data access for tenant-scoped {@link OrganizationMembership} roles.
 */
public interface OrganizationMembershipRepository extends JpaRepository<OrganizationMembership, UUID> {

    Optional<OrganizationMembership> findByOrganizationIdAndUserId(UUID organizationId, UUID userId);

    List<OrganizationMembership> findAllByOrganizationIdOrderByCreatedAtAsc(UUID organizationId);

    List<OrganizationMembership> findAllByUserId(UUID userId);
}
