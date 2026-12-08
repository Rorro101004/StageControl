package com.stagecontrol.catalog;

import com.stagecontrol.common.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public read-only endpoints for the global fighting game and character catalog.
 */
@RestController
@RequestMapping("/api/v1/games")
public class CatalogController {

    private final GameRepository gameRepository;
    private final GameCharacterRepository characterRepository;

    public CatalogController(GameRepository gameRepository, GameCharacterRepository characterRepository) {
        this.gameRepository = gameRepository;
        this.characterRepository = characterRepository;
    }

    @GetMapping
    public List<Game> listGames() {
        return gameRepository.findAllByActiveTrueOrderByNameAsc();
    }

    @GetMapping("/{gameId}/characters")
    public List<GameCharacter> listCharacters(@PathVariable UUID gameId) {
        if (!gameRepository.existsById(gameId)) {
            throw new NotFoundException("Game not found");
        }
        return characterRepository.findAllByGameIdOrderByNameAsc(gameId);
    }
}
