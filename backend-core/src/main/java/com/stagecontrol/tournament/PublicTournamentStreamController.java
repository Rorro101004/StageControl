package com.stagecontrol.tournament;

import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Public SSE stream for live tournament bracket updates.
 */
@RestController
@RequestMapping("/api/v1/tournaments")
public class PublicTournamentStreamController {

    private final BracketSseService bracketSseService;

    public PublicTournamentStreamController(BracketSseService bracketSseService) {
        this.bracketSseService = bracketSseService;
    }

    @GetMapping(value = "/{tournamentId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamTournament(@PathVariable UUID tournamentId) {
        return bracketSseService.subscribe(tournamentId);
    }
}
