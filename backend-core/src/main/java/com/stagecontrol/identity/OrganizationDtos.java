package com.stagecontrol.identity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/**
 * Request and response DTOs for organization and membership endpoints.
 */
public final class OrganizationDtos {

    private OrganizationDtos() {
    }

    public record CreateOrganizationRequest(
            @NotBlank @Size(min = 2, max = 80) @Pattern(regexp = "^[a-z0-9-]+$") String slug,
            @NotBlank @Size(min = 2, max = 120) String name
    ) {
    }

    public record UpsertMemberRequest(
            @NotNull UUID userId,
            @NotNull OrgRole role
    ) {
    }

    public record OrganizationResponse(
            UUID id,
            String slug,
            String name,
            UUID ownerUserId,
            Instant createdAt
    ) {
        public static OrganizationResponse from(Organization org) {
            return new OrganizationResponse(
                    org.getId(),
                    org.getSlug(),
                    org.getName(),
                    org.getOwnerUserId(),
                    org.getCreatedAt()
            );
        }
    }

    public record MemberResponse(
            UUID id,
            UUID organizationId,
            UUID userId,
            OrgRole role,
            Instant createdAt
    ) {
        public static MemberResponse from(OrganizationMembership membership) {
            return new MemberResponse(
                    membership.getId(),
                    membership.getOrganizationId(),
                    membership.getUserId(),
                    membership.getRole(),
                    membership.getCreatedAt()
            );
        }
    }
}
