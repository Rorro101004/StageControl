package com.stagecontrol.identity;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Request and response DTOs for authentication endpoints.
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(min = 2, max = 50) String gamerTag
    ) {
    }

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {
    }

    public record MembershipSummary(
            UUID organizationId,
            OrgRole role
    ) {
    }

    public record UserResponse(
            UUID id,
            String email,
            String gamerTag,
            PlatformRole platformRole,
            List<MembershipSummary> memberships
    ) {
        public static UserResponse from(User user) {
            return from(user, List.of());
        }

        public static UserResponse from(User user, List<OrganizationMembership> memberships) {
            List<MembershipSummary> summaries = memberships.stream()
                    .map(m -> new MembershipSummary(m.getOrganizationId(), m.getRole()))
                    .toList();
            return new UserResponse(
                    user.getId(),
                    user.getEmail(),
                    user.getGamerTag(),
                    user.getPlatformRole(),
                    summaries
            );
        }
    }

    public record AuthResponse(
            String accessToken,
            String tokenType,
            long expiresInMs,
            UserResponse user
    ) {
    }
}
