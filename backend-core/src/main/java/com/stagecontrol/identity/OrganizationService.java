package com.stagecontrol.identity;

import com.stagecontrol.common.ConflictException;
import com.stagecontrol.common.NotFoundException;
import com.stagecontrol.identity.OrganizationDtos.CreateOrganizationRequest;
import com.stagecontrol.identity.OrganizationDtos.MemberResponse;
import com.stagecontrol.identity.OrganizationDtos.OrganizationResponse;
import com.stagecontrol.identity.OrganizationDtos.UpsertMemberRequest;
import com.stagecontrol.identity.security.AuthenticatedUser;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages tenant organizations and their {@code ORG_ADMIN} / {@code STAFF} memberships.
 */
@Service
public class OrganizationService {

    private final OrganizationRepository organizationRepository;
    private final OrganizationMembershipRepository membershipRepository;
    private final UserRepository userRepository;

    public OrganizationService(
            OrganizationRepository organizationRepository,
            OrganizationMembershipRepository membershipRepository,
            UserRepository userRepository) {
        this.organizationRepository = organizationRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public OrganizationResponse create(CreateOrganizationRequest request, AuthenticatedUser creator) {
        String slug = request.slug().trim().toLowerCase(Locale.ROOT);
        if (organizationRepository.existsBySlugIgnoreCase(slug)) {
            throw new ConflictException("Organization slug already taken");
        }

        Organization org = organizationRepository.save(
                new Organization(null, slug, request.name().trim(), creator.userId()));
        membershipRepository.save(
                new OrganizationMembership(null, org.getId(), creator.userId(), OrgRole.ORG_ADMIN));
        return OrganizationResponse.from(org);
    }

    @Transactional(readOnly = true)
    public List<OrganizationResponse> listAll() {
        return organizationRepository.findAllByOrderByCreatedAtAsc().stream()
                .map(OrganizationResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrganizationResponse getById(UUID orgId) {
        Organization org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new NotFoundException("Organization not found"));
        return OrganizationResponse.from(org);
    }

    @Transactional(readOnly = true)
    public List<MemberResponse> listMembers(UUID orgId) {
        ensureOrganizationExists(orgId);
        return membershipRepository.findAllByOrganizationIdOrderByCreatedAtAsc(orgId).stream()
                .map(MemberResponse::from)
                .toList();
    }

    @Transactional
    public MemberResponse upsertMember(UUID orgId, UpsertMemberRequest request) {
        ensureOrganizationExists(orgId);
        if (!userRepository.existsById(request.userId())) {
            throw new NotFoundException("User not found");
        }

        OrganizationMembership membership = membershipRepository
                .findByOrganizationIdAndUserId(orgId, request.userId())
                .map(existing -> {
                    existing.setRole(request.role());
                    return existing;
                })
                .orElseGet(() -> new OrganizationMembership(null, orgId, request.userId(), request.role()));

        return MemberResponse.from(membershipRepository.save(membership));
    }

    private void ensureOrganizationExists(UUID orgId) {
        if (!organizationRepository.existsById(orgId)) {
            throw new NotFoundException("Organization not found");
        }
    }
}
