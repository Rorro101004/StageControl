package com.stagecontrol.tournament;

import com.stagecontrol.identity.security.AuthenticatedUser;
import com.stagecontrol.tournament.TournamentDtos.CheckInRequest;
import com.stagecontrol.tournament.TournamentDtos.CreateTournamentRequest;
import com.stagecontrol.tournament.TournamentDtos.MatchSetResponse;
import com.stagecontrol.tournament.TournamentDtos.ParticipantResponse;
import com.stagecontrol.tournament.TournamentDtos.ReportMatchResultRequest;
import com.stagecontrol.tournament.TournamentDtos.TournamentResponse;
import com.stagecontrol.tournament.TournamentDtos.UpdateStreamUrlRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant-isolated REST endpoints for tournaments, registration, brackets, and match reporting.
 */
@RestController
@RequestMapping("/api/v1/organizations/{orgId}/tournaments")
public class TournamentController {

    private final TournamentService tournamentService;

    public TournamentController(TournamentService tournamentService) {
        this.tournamentService = tournamentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@tenantGuard.isOrgAdmin(#orgId)")
    public TournamentResponse createTournament(
            @PathVariable UUID orgId,
            @Valid @RequestBody CreateTournamentRequest request) {
        return tournamentService.createTournament(orgId, request);
    }

    @GetMapping
    public List<TournamentResponse> listTournaments(@PathVariable UUID orgId) {
        return tournamentService.listTournaments(orgId);
    }

    @GetMapping("/{tournamentId}")
    public TournamentResponse getTournament(
            @PathVariable UUID orgId,
            @PathVariable UUID tournamentId) {
        return tournamentService.getTournament(orgId, tournamentId);
    }

    @PostMapping("/{tournamentId}/open-registration")
    @PreAuthorize("@tenantGuard.isOrgAdmin(#orgId)")
    public TournamentResponse openRegistration(
            @PathVariable UUID orgId,
            @PathVariable UUID tournamentId) {
        return tournamentService.openRegistration(orgId, tournamentId);
    }

    @PatchMapping("/{tournamentId}/stream-url")
    @PreAuthorize("@tenantGuard.isOrgAdmin(#orgId)")
    public TournamentResponse updateStreamUrl(
            @PathVariable UUID orgId,
            @PathVariable UUID tournamentId,
            @Valid @RequestBody UpdateStreamUrlRequest request) {
        return tournamentService.updateStreamUrl(orgId, tournamentId, request.streamEmbedUrl());
    }

    @GetMapping("/{tournamentId}/participants")
    public List<ParticipantResponse> listParticipants(
            @PathVariable UUID orgId,
            @PathVariable UUID tournamentId) {
        return tournamentService.listParticipants(orgId, tournamentId);
    }

    @PostMapping("/{tournamentId}/participants")
    @ResponseStatus(HttpStatus.CREATED)
    public ParticipantResponse registerParticipant(
            @PathVariable UUID orgId,
            @PathVariable UUID tournamentId,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return tournamentService.registerParticipant(orgId, tournamentId, user);
    }

    @PatchMapping("/{tournamentId}/participants/{userId}/check-in")
    @PreAuthorize("@tenantGuard.isOrgStaffOrAdmin(#orgId)")
    public ParticipantResponse checkInParticipant(
            @PathVariable UUID orgId,
            @PathVariable UUID tournamentId,
            @PathVariable UUID userId,
            @RequestBody(required = false) CheckInRequest request) {
        Integer seed = request != null ? request.seedNumber() : null;
        return tournamentService.checkInParticipant(orgId, tournamentId, userId, seed);
    }

    @PostMapping("/{tournamentId}/start")
    @PreAuthorize("@tenantGuard.isOrgAdmin(#orgId)")
    public List<MatchSetResponse> startTournament(
            @PathVariable UUID orgId,
            @PathVariable UUID tournamentId) {
        return tournamentService.startTournament(orgId, tournamentId);
    }

    @GetMapping("/{tournamentId}/sets")
    public List<MatchSetResponse> listMatchSets(
            @PathVariable UUID orgId,
            @PathVariable UUID tournamentId) {
        return tournamentService.listMatchSets(orgId, tournamentId);
    }

    @PostMapping("/{tournamentId}/sets/{setId}/result")
    @PreAuthorize("@tenantGuard.isOrgStaffOrAdmin(#orgId)")
    public MatchSetResponse reportMatchResult(
            @PathVariable UUID orgId,
            @PathVariable UUID tournamentId,
            @PathVariable UUID setId,
            @Valid @RequestBody ReportMatchResultRequest request) {
        return tournamentService.reportMatchResult(orgId, tournamentId, setId, request);
    }
}
