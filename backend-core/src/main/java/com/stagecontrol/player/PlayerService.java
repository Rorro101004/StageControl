package com.stagecontrol.player;

import com.stagecontrol.catalog.Game;
import com.stagecontrol.catalog.GameCharacter;
import com.stagecontrol.catalog.GameCharacterRepository;
import com.stagecontrol.catalog.GameRepository;
import com.stagecontrol.common.BadRequestException;
import com.stagecontrol.common.NotFoundException;
import com.stagecontrol.identity.User;
import com.stagecontrol.identity.UserRepository;
import com.stagecontrol.player.PlayerDtos.CharacterAffinityInput;
import com.stagecontrol.player.PlayerDtos.PlayerCharacterResponse;
import com.stagecontrol.player.PlayerDtos.PlayerProfileResponse;
import com.stagecontrol.player.PlayerDtos.UpdatePlayerCharactersRequest;
import com.stagecontrol.player.PlayerDtos.UpdateProfileRequest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Manages global player competitive profiles, character affinities, and S3 avatar uploads.
 */
@Service
public class PlayerService {

    private final UserRepository userRepository;
    private final PlayerProfileRepository profileRepository;
    private final PlayerCharacterRepository playerCharacterRepository;
    private final GameRepository gameRepository;
    private final GameCharacterRepository characterRepository;
    private final AvatarStorageService avatarStorageService;

    public PlayerService(
            UserRepository userRepository,
            PlayerProfileRepository profileRepository,
            PlayerCharacterRepository playerCharacterRepository,
            GameRepository gameRepository,
            GameCharacterRepository characterRepository,
            AvatarStorageService avatarStorageService) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.playerCharacterRepository = playerCharacterRepository;
        this.gameRepository = gameRepository;
        this.characterRepository = characterRepository;
        this.avatarStorageService = avatarStorageService;
    }

    @Transactional(readOnly = true)
    public List<PlayerProfileResponse> listPlayers(String q, String country, UUID gameId, UUID characterId) {
        List<User> users = userRepository.findAll();
        if (users.isEmpty()) {
            return List.of();
        }
        List<UUID> userIds = users.stream().map(User::getId).toList();
        Map<UUID, PlayerProfile> profilesByUserId = profileRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(PlayerProfile::getUserId, p -> p));
        Map<UUID, List<PlayerCharacter>> charsByUserId = new HashMap<>();
        for (PlayerCharacter pc : playerCharacterRepository.findAllByUserIdIn(userIds)) {
            charsByUserId.computeIfAbsent(pc.getUserId(), ignored -> new ArrayList<>()).add(pc);
        }
        Map<UUID, GameCharacter> catalogChars = characterRepository.findAll().stream()
                .collect(Collectors.toMap(GameCharacter::getId, c -> c));

        String query = q != null && !q.isBlank() ? q.trim().toLowerCase(Locale.ROOT) : null;
        String countryFilter = country != null && !country.isBlank()
                ? country.trim().toUpperCase(Locale.ROOT) : null;

        return users.stream()
                .sorted(Comparator.comparing(User::getGamerTag, String.CASE_INSENSITIVE_ORDER))
                .filter(u -> matchesFilters(
                        u,
                        profilesByUserId.get(u.getId()),
                        charsByUserId.getOrDefault(u.getId(), List.of()),
                        query,
                        countryFilter,
                        gameId,
                        characterId))
                .map(u -> toResponse(
                        u,
                        profilesByUserId.get(u.getId()),
                        charsByUserId.getOrDefault(u.getId(), List.of()),
                        catalogChars))
                .toList();
    }

    @Transactional(readOnly = true)
    public PlayerProfileResponse getPlayer(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Player not found"));
        PlayerProfile profile = profileRepository.findById(userId).orElse(null);
        List<PlayerCharacter> playerChars = playerCharacterRepository.findAllByUserId(userId);
        Map<UUID, GameCharacter> catalogChars = playerChars.isEmpty()
                ? Map.of()
                : characterRepository.findAllById(
                        playerChars.stream().map(PlayerCharacter::getCharacterId).toList())
                        .stream()
                        .collect(Collectors.toMap(GameCharacter::getId, c -> c));
        return toResponse(user, profile, playerChars, catalogChars);
    }

    @Transactional
    public PlayerProfileResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Player not found"));
        PlayerProfile profile = profileRepository.findById(userId).orElseGet(() -> new PlayerProfile(userId));
        profile.setCountryCode(normalizeCountryCode(request.countryCode()));
        profile.setTeamTag(blankToNull(request.teamTag()));
        profile.setBio(blankToNull(request.bio()));
        profileRepository.save(profile);
        return getPlayer(userId);
    }

    @Transactional
    public PlayerProfileResponse updateCharacters(UUID userId, UpdatePlayerCharactersRequest request) {
        userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Player not found"));
        gameRepository.findById(request.gameId())
                .filter(Game::isActive)
                .orElseThrow(() -> new NotFoundException("Active game not found"));

        Set<UUID> charIds = new HashSet<>();
        for (CharacterAffinityInput entry : request.characters()) {
            if (!charIds.add(entry.characterId())) {
                throw new BadRequestException("Duplicate characterId in roster update");
            }
        }
        if (!charIds.isEmpty()) {
            long validCount = characterRepository.countByGameIdAndIdIn(request.gameId(), charIds);
            if (validCount != charIds.size()) {
                throw new BadRequestException("One or more characters do not belong to the specified game");
            }
        }

        playerCharacterRepository.deleteAllByUserIdAndGameId(userId, request.gameId());
        playerCharacterRepository.flush();

        if (!request.characters().isEmpty()) {
            List<PlayerCharacter> entities = request.characters().stream()
                    .map(c -> new PlayerCharacter(userId, request.gameId(), c.characterId(), c.affinity()))
                    .toList();
            playerCharacterRepository.saveAll(entities);
        }
        return getPlayer(userId);
    }

    @Transactional
    public PlayerProfileResponse uploadAvatar(UUID userId, MultipartFile file) {
        userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Player not found"));
        PlayerProfile profile = profileRepository.findById(userId).orElseGet(() -> new PlayerProfile(userId));
        String objectKey = avatarStorageService.uploadAvatar(userId, file, profile.getAvatarObjectKey());
        profile.setAvatarObjectKey(objectKey);
        profileRepository.save(profile);
        return getPlayer(userId);
    }

    private PlayerProfileResponse toResponse(
            User user,
            PlayerProfile profile,
            List<PlayerCharacter> playerChars,
            Map<UUID, GameCharacter> catalogChars) {
        List<PlayerCharacterResponse> charResponses = playerChars.stream()
                .map(pc -> {
                    GameCharacter c = catalogChars.get(pc.getCharacterId());
                    return new PlayerCharacterResponse(
                            pc.getGameId(),
                            pc.getCharacterId(),
                            c != null ? c.getSlug() : null,
                            c != null ? c.getName() : null,
                            pc.getAffinity()
                    );
                })
                .sorted(Comparator
                        .comparing((PlayerCharacterResponse r) -> r.affinity() == CharacterAffinity.MAIN ? 0 : 1)
                        .thenComparing(r -> r.characterName() != null ? r.characterName() : ""))
                .toList();

        return new PlayerProfileResponse(
                user.getId(),
                user.getGamerTag(),
                profile != null ? profile.getCountryCode() : null,
                profile != null ? profile.getTeamTag() : null,
                profile != null ? profile.getBio() : null,
                profile != null ? avatarStorageService.toPublicUrl(profile.getAvatarObjectKey()) : null,
                profile != null ? profile.getUpdatedAt() : null,
                charResponses
        );
    }

    private static boolean matchesFilters(
            User user,
            PlayerProfile profile,
            List<PlayerCharacter> chars,
            String query,
            String countryFilter,
            UUID gameId,
            UUID characterId) {
        if (query != null) {
            boolean matchesTag = user.getGamerTag().toLowerCase(Locale.ROOT).contains(query);
            boolean matchesTeam = profile != null
                    && profile.getTeamTag() != null
                    && profile.getTeamTag().toLowerCase(Locale.ROOT).contains(query);
            if (!matchesTag && !matchesTeam) {
                return false;
            }
        }
        if (countryFilter != null) {
            if (profile == null || !countryFilter.equalsIgnoreCase(profile.getCountryCode())) {
                return false;
            }
        }
        if (gameId != null && chars.stream().noneMatch(c -> gameId.equals(c.getGameId()))) {
            return false;
        }
        if (characterId != null && chars.stream().noneMatch(c -> characterId.equals(c.getCharacterId()))) {
            return false;
        }
        return true;
    }

    private static String normalizeCountryCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim().toUpperCase(Locale.ROOT);
        if (!trimmed.matches("^[A-Z]{2}$")) {
            throw new BadRequestException("countryCode must be a 2-letter ISO code");
        }
        return trimmed;
    }

    private static String blankToNull(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
    }
}
