package com.stagecontrol.identity.security;

import com.stagecontrol.identity.OrgRole;
import com.stagecontrol.identity.OrganizationMembershipRepository;
import com.stagecontrol.identity.PlatformRole;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Hybrid RBAC guard combining global platform roles and tenant-scoped {@code organization_memberships}.
 * Referenced in {@code @PreAuthorize} expressions as {@code @tenantGuard}.
 */
@Component("tenantGuard")
public class TenantAccessGuard {

    private final OrganizationMembershipRepository membershipRepository;

    public TenantAccessGuard(OrganizationMembershipRepository membershipRepository) {
        this.membershipRepository = membershipRepository;
    }

    public boolean isSuperAdmin() {
        return currentUser()
                .map(user -> user.platformRole() == PlatformRole.SUPER_ADMIN)
                .orElse(false);
    }

    public boolean isOrgAdmin(UUID organizationId) {
        return hasOrgRole(organizationId, OrgRole.ORG_ADMIN);
    }

    public boolean isOrgStaffOrAdmin(UUID organizationId) {
        return hasOrgRole(organizationId, OrgRole.ORG_ADMIN, OrgRole.STAFF);
    }

    public boolean hasOrgRole(UUID organizationId, OrgRole... allowedRoles) {
        if (organizationId == null || allowedRoles == null || allowedRoles.length == 0) {
            return false;
        }
        AuthenticatedUser user = currentUser().orElse(null);
        if (user == null) {
            return false;
        }
        if (user.platformRole() == PlatformRole.SUPER_ADMIN) {
            return true;
        }
        Set<OrgRole> allowed = EnumSet.copyOf(Arrays.asList(allowedRoles));
        return membershipRepository.findByOrganizationIdAndUserId(organizationId, user.userId())
                .map(membership -> allowed.contains(membership.getRole()))
                .orElse(false);
    }

    private Optional<AuthenticatedUser> currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return Optional.empty();
        }
        if (auth.getPrincipal() instanceof AuthenticatedUser user) {
            return Optional.of(user);
        }
        return Optional.empty();
    }
}
