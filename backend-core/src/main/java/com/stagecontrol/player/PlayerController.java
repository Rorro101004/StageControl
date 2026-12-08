package com.stagecontrol.player;

import com.stagecontrol.identity.security.AuthenticatedUser;
import com.stagecontrol.player.PlayerDtos.PlayerProfileResponse;
import com.stagecontrol.player.PlayerDtos.UpdatePlayerCharactersRequest;
import com.stagecontrol.player.PlayerDtos.UpdateProfileRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Public player directory/profile endpoints and authenticated self-service profile updates.
 */
@RestController
@RequestMapping("/api/v1/players")
public class PlayerController {

    private final PlayerService playerService;

    public PlayerController(PlayerService playerService) {
        this.playerService = playerService;
    }

    @GetMapping
    public List<PlayerProfileResponse> listPlayers(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) UUID gameId,
            @RequestParam(required = false) UUID characterId) {
        return playerService.listPlayers(q, country, gameId, characterId);
    }

    @GetMapping("/{userId}")
    public PlayerProfileResponse getPlayer(@PathVariable UUID userId) {
        return playerService.getPlayer(userId);
    }

    @PutMapping("/me/profile")
    public PlayerProfileResponse updateProfile(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody UpdateProfileRequest request) {
        return playerService.updateProfile(user.userId(), request);
    }

    @PutMapping("/me/characters")
    public PlayerProfileResponse updateCharacters(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody UpdatePlayerCharactersRequest request) {
        return playerService.updateCharacters(user.userId(), request);
    }

    @PostMapping(value = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PlayerProfileResponse uploadAvatar(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestPart("file") MultipartFile file) {
        return playerService.uploadAvatar(user.userId(), file);
    }
}
