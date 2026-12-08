package com.stagecontrol.tournament;

import com.stagecontrol.tournament.TournamentDtos.TournamentResponse;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Public tournament lookup and SSE stream endpoints.
 */
@RestController
@RequestMapping("/api/v1/tournaments")
public class PublicTournamentStreamController {

    private final BracketSseService bracketSseService;
    private final TournamentService tournamentService;

    public PublicTournamentStreamController(
            BracketSseService bracketSseService,
            TournamentService tournamentService) {
        this.bracketSseService = bracketSseService;
        this.tournamentService = tournamentService;
    }

    @GetMapping("/{tournamentId}")
    public TournamentResponse getTournamentById(@PathVariable UUID tournamentId) {
        return tournamentService.getTournamentById(tournamentId);
    }

    @GetMapping(value = "/{tournamentId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamTournament(@PathVariable UUID tournamentId) {
        return bracketSseService.subscribe(tournamentId);
    }
}
