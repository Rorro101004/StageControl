package com.stagecontrol.identity;

import com.stagecontrol.identity.OrganizationDtos.CreateOrganizationRequest;
import com.stagecontrol.identity.OrganizationDtos.MemberResponse;
import com.stagecontrol.identity.OrganizationDtos.OrganizationResponse;
import com.stagecontrol.identity.OrganizationDtos.UpsertMemberRequest;
import com.stagecontrol.identity.security.AuthenticatedUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for multi-tenant organizations and role memberships.
 */
@RestController
@RequestMapping("/api/v1/organizations")
public class OrganizationController {

    private final OrganizationService organizationService;

    public OrganizationController(OrganizationService organizationService) {
        this.organizationService = organizationService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrganizationResponse create(
            @Valid @RequestBody CreateOrganizationRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return organizationService.create(request, user);
    }

    @GetMapping
    public List<OrganizationResponse> listAll() {
        return organizationService.listAll();
    }

    @GetMapping("/{orgId}")
    public OrganizationResponse getById(@PathVariable UUID orgId) {
        return organizationService.getById(orgId);
    }

    @GetMapping("/{orgId}/members")
    @PreAuthorize("@tenantGuard.isOrgStaffOrAdmin(#orgId)")
    public List<MemberResponse> listMembers(@PathVariable UUID orgId) {
        return organizationService.listMembers(orgId);
    }

    @PostMapping("/{orgId}/members")
    @PreAuthorize("@tenantGuard.isOrgAdmin(#orgId)")
    public MemberResponse upsertMember(
            @PathVariable UUID orgId,
            @Valid @RequestBody UpsertMemberRequest request) {
        return organizationService.upsertMember(orgId, request);
    }
}
