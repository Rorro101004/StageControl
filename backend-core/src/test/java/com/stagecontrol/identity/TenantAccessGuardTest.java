package com.stagecontrol.identity;

import com.stagecontrol.identity.security.AuthenticatedUser;
import com.stagecontrol.identity.security.TenantAccessGuard;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class TenantAccessGuardTest {

    @TestConfiguration
    static class GuardTestConfig {
        @Bean
        GuardedOperations guardedOperations() {
            return new GuardedOperations();
        }
    }

    static class GuardedOperations {

        @PreAuthorize("@tenantGuard.isSuperAdmin()")
        public String superAdminOnly() {
            return "ok";
        }

        @PreAuthorize("@tenantGuard.isOrgAdmin(#orgId)")
        public String orgAdminOnly(UUID orgId) {
            return "ok";
        }

        @PreAuthorize("@tenantGuard.isOrgStaffOrAdmin(#orgId)")
        public String orgStaffOrAdminOnly(UUID orgId) {
            return "ok";
        }
    }

    @Autowired
    private TenantAccessGuard tenantAccessGuard;

    @Autowired
    private GuardedOperations guardedOperations;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID orgA;
    private UUID orgB;
    private UUID superAdminId;
    private UUID orgAdminId;
    private UUID staffId;
    private UUID plainUserId;

    @BeforeEach
    void setupFixtures() {
        orgA = UUID.randomUUID();
        orgB = UUID.randomUUID();
        superAdminId = UUID.randomUUID();
        orgAdminId = UUID.randomUUID();
        staffId = UUID.randomUUID();
        plainUserId = UUID.randomUUID();

        insertUser(superAdminId, "rbac-test-super@stagecontrol.local", "Super_Test", "SUPER_ADMIN");
        insertUser(orgAdminId, "rbac-test-admin@stagecontrol.local", "OrgAdmin_Test", "USER");
        insertUser(staffId, "rbac-test-staff@stagecontrol.local", "Staff_Test", "USER");
        insertUser(plainUserId, "rbac-test-user@stagecontrol.local", "PlainUser_Test", "USER");

        jdbcTemplate.update(
                "INSERT INTO organizations (id, slug, name, owner_user_id) VALUES (?, ?, ?, ?)",
                orgA, "rbac-org-a-" + orgA.toString().substring(0, 8), "RBAC Org A", orgAdminId);
        jdbcTemplate.update(
                "INSERT INTO organizations (id, slug, name, owner_user_id) VALUES (?, ?, ?, ?)",
                orgB, "rbac-org-b-" + orgB.toString().substring(0, 8), "RBAC Org B", superAdminId);

        jdbcTemplate.update(
                "INSERT INTO organization_memberships (id, organization_id, user_id, role) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), orgA, orgAdminId, "ORG_ADMIN");
        jdbcTemplate.update(
                "INSERT INTO organization_memberships (id, organization_id, user_id, role) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), orgA, staffId, "STAFF");
    }

    @AfterEach
    void cleanupFixtures() {
        SecurityContextHolder.clearContext();
        jdbcTemplate.update("DELETE FROM organization_memberships WHERE organization_id IN (?, ?)", orgA, orgB);
        jdbcTemplate.update("DELETE FROM organizations WHERE id IN (?, ?)", orgA, orgB);
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?, ?, ?)",
                superAdminId, orgAdminId, staffId, plainUserId);
    }

    @Test
    void orgAdminHasAccessOnlyInOwnOrganization() {
        runAs(orgAdminId, "rbac-test-admin@stagecontrol.local", "OrgAdmin_Test", PlatformRole.USER, () -> {
            assertThat(tenantAccessGuard.isSuperAdmin()).isFalse();
            assertThat(tenantAccessGuard.isOrgAdmin(orgA)).isTrue();
            assertThat(tenantAccessGuard.isOrgStaffOrAdmin(orgA)).isTrue();
            assertThat(tenantAccessGuard.isOrgAdmin(orgB)).isFalse();
            assertThat(tenantAccessGuard.isOrgStaffOrAdmin(orgB)).isFalse();

            assertThat(guardedOperations.orgAdminOnly(orgA)).isEqualTo("ok");
            assertThat(guardedOperations.orgStaffOrAdminOnly(orgA)).isEqualTo("ok");
            assertThatThrownBy(() -> guardedOperations.orgAdminOnly(orgB))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> guardedOperations.superAdminOnly())
                    .isInstanceOf(AccessDeniedException.class);
        });
    }

    @Test
    void staffCanRunStaffOperationsButNotAdminOperations() {
        runAs(staffId, "rbac-test-staff@stagecontrol.local", "Staff_Test", PlatformRole.USER, () -> {
            assertThat(tenantAccessGuard.isOrgAdmin(orgA)).isFalse();
            assertThat(tenantAccessGuard.isOrgStaffOrAdmin(orgA)).isTrue();
            assertThat(tenantAccessGuard.isOrgStaffOrAdmin(orgB)).isFalse();

            assertThat(guardedOperations.orgStaffOrAdminOnly(orgA)).isEqualTo("ok");
            assertThatThrownBy(() -> guardedOperations.orgAdminOnly(orgA))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> guardedOperations.orgStaffOrAdminOnly(orgB))
                    .isInstanceOf(AccessDeniedException.class);
        });
    }

    @Test
    void plainUserAndUnauthenticatedHaveNoAdminOrStaffAccess() {
        runAs(plainUserId, "rbac-test-user@stagecontrol.local", "PlainUser_Test", PlatformRole.USER, () -> {
            assertThat(tenantAccessGuard.isOrgAdmin(orgA)).isFalse();
            assertThat(tenantAccessGuard.isOrgStaffOrAdmin(orgA)).isFalse();
            assertThatThrownBy(() -> guardedOperations.orgStaffOrAdminOnly(orgA))
                    .isInstanceOf(AccessDeniedException.class);
        });

        SecurityContextHolder.clearContext();
        assertThat(tenantAccessGuard.isSuperAdmin()).isFalse();
        assertThat(tenantAccessGuard.isOrgAdmin(orgA)).isFalse();
        assertThatThrownBy(() -> guardedOperations.orgStaffOrAdminOnly(orgA))
                .isInstanceOfAny(AccessDeniedException.class, AuthenticationException.class);
    }

    @Test
    void superAdminHasPlatformAndTenantAccess() {
        runAs(superAdminId, "rbac-test-super@stagecontrol.local", "Super_Test", PlatformRole.SUPER_ADMIN, () -> {
            assertThat(tenantAccessGuard.isSuperAdmin()).isTrue();
            assertThat(tenantAccessGuard.isOrgAdmin(orgA)).isTrue();
            assertThat(tenantAccessGuard.isOrgAdmin(orgB)).isTrue();

            assertThat(guardedOperations.superAdminOnly()).isEqualTo("ok");
            assertThat(guardedOperations.orgAdminOnly(orgA)).isEqualTo("ok");
            assertThat(guardedOperations.orgAdminOnly(orgB)).isEqualTo("ok");
        });
    }

    private void insertUser(UUID id, String email, String gamerTag, String platformRole) {
        jdbcTemplate.update(
                "INSERT INTO users (id, email, password_hash, gamer_tag, platform_role) VALUES (?, ?, ?, ?, ?)",
                id, email, "$2a$10$dummyhashfortests000000000000000000000000000000000", gamerTag, platformRole);
    }

    private void runAs(UUID userId, String email, String gamerTag, PlatformRole role, Runnable action) {
        var principal = new AuthenticatedUser(userId, email, gamerTag, role);
        var auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            action.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
