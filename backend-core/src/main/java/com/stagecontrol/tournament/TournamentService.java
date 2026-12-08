package com.stagecontrol.tournament;

import com.stagecontrol.catalog.GameCharacterRepository;
import com.stagecontrol.catalog.GameRepository;
import com.stagecontrol.common.BadRequestException;
import com.stagecontrol.common.ConflictException;
import com.stagecontrol.common.NotFoundException;
import com.stagecontrol.events.BracketLiveEvent;
import com.stagecontrol.events.MatchCompletedEvent;
import com.stagecontrol.identity.OrganizationRepository;
import com.stagecontrol.identity.security.AuthenticatedUser;
import com.stagecontrol.tournament.TournamentDtos.CreateTournamentRequest;
import com.stagecontrol.tournament.TournamentDtos.GameResultInput;
import com.stagecontrol.tournament.TournamentDtos.MatchSetResponse;
import com.stagecontrol.tournament.TournamentDtos.ParticipantResponse;
import com.stagecontrol.tournament.TournamentDtos.ReportMatchResultRequest;
import com.stagecontrol.tournament.TournamentDtos.TournamentResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages tenant-isolated tournaments, single-elimination brackets, and match reporting.
 */
@Service
public class TournamentService {

    private final TournamentRepository tournamentRepository;
    private final TournamentParticipantRepository participantRepository;
    private final MatchSetRepository matchSetRepository;
    private final MatchGameRepository matchGameRepository;
    private final OrganizationRepository organizationRepository;
    private final GameRepository gameRepository;
    private final GameCharacterRepository characterRepository;
    private final ApplicationEventPublisher eventPublisher;

    public TournamentService(
            TournamentRepository tournamentRepository,
            TournamentParticipantRepository participantRepository,
            MatchSetRepository matchSetRepository,
            MatchGameRepository matchGameRepository,
            OrganizationRepository organizationRepository,
            GameRepository gameRepository,
            GameCharacterRepository characterRepository,
            ApplicationEventPublisher eventPublisher) {
        this.tournamentRepository = tournamentRepository;
        this.participantRepository = participantRepository;
        this.matchSetRepository = matchSetRepository;
        this.matchGameRepository = matchGameRepository;
        this.organizationRepository = organizationRepository;
        this.gameRepository = gameRepository;
        this.characterRepository = characterRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public TournamentResponse createTournament(UUID orgId, CreateTournamentRequest request) {
        if (!organizationRepository.existsById(orgId)) {
            throw new NotFoundException("Organization not found");
        }
        var game = gameRepository.findById(request.gameId())
                .filter(g -> g.isActive())
                .orElseThrow(() -> new NotFoundException("Active game not found"));

        BracketFormat format = request.bracketFormat() != null
                ? request.bracketFormat()
                : BracketFormat.SINGLE_ELIMINATION;

        short bestOf = request.bestOf() != null ? request.bestOf() : (short) 3;
        if (bestOf != 1 && bestOf != 3 && bestOf != 5) {
            throw new BadRequestException("bestOf must be 1, 3, or 5");
        }

        Tournament tournament = new Tournament(
                null,
                orgId,
                game.getId(),
                request.name().trim(),
                format,
                bestOf,
                TournamentStatus.DRAFT,
                request.startsAt()
        );
        tournament.setStreamEmbedUrl(normalizeStreamUrl(request.streamEmbedUrl()));
        return TournamentResponse.from(tournamentRepository.save(tournament));
    }

    @Transactional(readOnly = true)
    public List<TournamentResponse> listTournaments(UUID orgId) {
        if (!organizationRepository.existsById(orgId)) {
            throw new NotFoundException("Organization not found");
        }
        return tournamentRepository.findAllByOrganizationIdOrderByCreatedAtDesc(orgId).stream()
                .map(TournamentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public TournamentResponse getTournament(UUID orgId, UUID tournamentId) {
        return TournamentResponse.from(loadTournament(orgId, tournamentId));
    }

    @Transactional(readOnly = true)
    public TournamentResponse getTournamentById(UUID tournamentId) {
        return tournamentRepository.findById(tournamentId)
                .map(TournamentResponse::from)
                .orElseThrow(() -> new NotFoundException("Tournament not found"));
    }

    @Transactional(readOnly = true)
    public List<ParticipantResponse> listParticipants(UUID orgId, UUID tournamentId) {
        loadTournament(orgId, tournamentId);
        return participantRepository
                .findAllByTournamentIdAndOrganizationIdOrderByRegisteredAtAsc(tournamentId, orgId)
                .stream()
                .map(ParticipantResponse::from)
                .toList();
    }

    @Transactional
    public TournamentResponse openRegistration(UUID orgId, UUID tournamentId) {
        Tournament tournament = loadTournament(orgId, tournamentId);
        if (tournament.getStatus() != TournamentStatus.DRAFT) {
            throw new BadRequestException("Tournament must be in DRAFT to open registration");
        }
        tournament.setStatus(TournamentStatus.REGISTRATION);
        return TournamentResponse.from(tournamentRepository.save(tournament));
    }

    @Transactional
    public TournamentResponse updateStreamUrl(UUID orgId, UUID tournamentId, String streamEmbedUrl) {
        Tournament tournament = loadTournament(orgId, tournamentId);
        tournament.setStreamEmbedUrl(normalizeStreamUrl(streamEmbedUrl));
        return TournamentResponse.from(tournamentRepository.save(tournament));
    }

    @Transactional
    public ParticipantResponse registerParticipant(UUID orgId, UUID tournamentId, AuthenticatedUser user) {
        Tournament tournament = loadTournament(orgId, tournamentId);
        if (tournament.getStatus() != TournamentStatus.REGISTRATION) {
            throw new BadRequestException("Tournament registration is not open");
        }
        if (participantRepository.existsByTournamentIdAndOrganizationIdAndUserId(
                tournamentId, orgId, user.userId())) {
            throw new ConflictException("User is already registered in this tournament");
        }

        TournamentParticipant saved = participantRepository.save(new TournamentParticipant(
                null,
                tournamentId,
                orgId,
                user.userId(),
                null,
                false
        ));
        return ParticipantResponse.from(saved);
    }

    @Transactional
    public ParticipantResponse checkInParticipant(
            UUID orgId,
            UUID tournamentId,
            UUID userId,
            Integer seedNumber) {
        Tournament tournament = loadTournament(orgId, tournamentId);
        if (tournament.getStatus() != TournamentStatus.REGISTRATION) {
            throw new BadRequestException("Check-in is only allowed during REGISTRATION");
        }
        if (seedNumber != null && seedNumber <= 0) {
            throw new BadRequestException("seedNumber must be positive");
        }

        TournamentParticipant participant = participantRepository
                .findByTournamentIdAndOrganizationIdAndUserId(tournamentId, orgId, userId)
                .orElseThrow(() -> new NotFoundException("Participant not found"));

        participant.setCheckedIn(true);
        if (seedNumber != null) {
            participant.setSeedNumber(seedNumber);
        }
        return ParticipantResponse.from(participantRepository.save(participant));
    }

    @Transactional
    public List<MatchSetResponse> startTournament(UUID orgId, UUID tournamentId) {
        Tournament tournament = loadTournament(orgId, tournamentId);
        if (tournament.getStatus() != TournamentStatus.REGISTRATION) {
            throw new BadRequestException("Tournament must be in REGISTRATION to start");
        }

        List<TournamentParticipant> checkedIn = new ArrayList<>(participantRepository
                .findAllByTournamentIdAndOrganizationIdAndCheckedInTrueOrderByRegisteredAtAsc(tournamentId, orgId));
        if (checkedIn.size() < 2) {
            throw new BadRequestException("At least 2 checked-in participants are required to start");
        }

        checkedIn.sort(Comparator
                .comparing(TournamentParticipant::getSeedNumber, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(TournamentParticipant::getRegisteredAt));

        for (int i = 0; i < checkedIn.size(); i++) {
            checkedIn.get(i).setSeedNumber(i + 1);
        }
        participantRepository.saveAll(checkedIn);

        List<MatchSet> sets = tournament.getBracketFormat() == BracketFormat.DOUBLE_ELIMINATION
                ? generateDoubleEliminationBracket(tournament, checkedIn)
                : generateSingleEliminationBracket(tournament, checkedIn);
        tournament.setStatus(TournamentStatus.IN_PROGRESS);
        tournamentRepository.save(tournament);
        eventPublisher.publishEvent(BracketLiveEvent.tournamentStarted(tournament));

        return sets.stream()
                .sorted(bracketSetComparator())
                .map(s -> MatchSetResponse.from(s, List.of()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MatchSetResponse> listMatchSets(UUID orgId, UUID tournamentId) {
        loadTournament(orgId, tournamentId);
        return matchSetRepository
                .findAllByTournamentIdAndOrganizationIdOrderByRoundNumberAscMatchNumberAsc(tournamentId, orgId)
                .stream()
                .sorted(bracketSetComparator())
                .map(set -> MatchSetResponse.from(set, matchGameRepository.findAllBySetIdOrderByGameNumberAsc(set.getId())))
                .toList();
    }

    @Transactional
    public MatchSetResponse reportMatchResult(
            UUID orgId,
            UUID tournamentId,
            UUID setId,
            ReportMatchResultRequest request) {
        Tournament tournament = loadTournament(orgId, tournamentId);
        if (tournament.getStatus() != TournamentStatus.IN_PROGRESS) {
            throw new BadRequestException("Tournament is not IN_PROGRESS");
        }

        MatchSet matchSet = matchSetRepository.findByIdAndTournamentIdAndOrganizationId(setId, tournamentId, orgId)
                .orElseThrow(() -> new NotFoundException("Match set not found"));
        if (matchSet.getStatus() != MatchSetStatus.READY && matchSet.getStatus() != MatchSetStatus.IN_PROGRESS) {
            throw new BadRequestException("Match set is not ready for result reporting");
        }
        UUID p1 = matchSet.getPlayer1UserId();
        UUID p2 = matchSet.getPlayer2UserId();
        if (p1 == null || p2 == null) {
            throw new BadRequestException("Match set does not have two assigned players");
        }

        validateCharactersBelongToGame(tournament.getGameId(), request.games());
        ScoreTally tally = tallyGames(request.games(), p1, p2);

        List<MatchGame> savedGames = saveGames(matchSet.getId(), orgId, request.games());

        UUID winnerId = tally.p1Score() > tally.p2Score() ? p1 : p2;
        matchSet.setPlayer1Score(tally.p1Score());
        matchSet.setPlayer2Score(tally.p2Score());
        matchSet.setWinnerUserId(winnerId);
        matchSet.setStatus(MatchSetStatus.COMPLETED);
        matchSet.setCompletedAt(Instant.now());
        matchSetRepository.save(matchSet);

        advanceWinnerOrCompleteTournament(tournament, matchSet, winnerId);

        Integer p1Seed = findSeed(tournamentId, orgId, p1);
        Integer p2Seed = findSeed(tournamentId, orgId, p2);
        eventPublisher.publishEvent(MatchCompletedEvent.from(tournament, matchSet, p1Seed, p2Seed, savedGames));
        eventPublisher.publishEvent(BracketLiveEvent.matchCompleted(tournament, matchSet));

        return MatchSetResponse.from(matchSet, savedGames);
    }

    private Tournament loadTournament(UUID orgId, UUID tournamentId) {
        return tournamentRepository.findByIdAndOrganizationId(tournamentId, orgId)
                .orElseThrow(() -> new NotFoundException("Tournament not found"));
    }

    private List<MatchSet> generateSingleEliminationBracket(
            Tournament tournament,
            List<TournamentParticipant> seededParticipants) {
        int count = seededParticipants.size();
        int bracketSize = Integer.highestOneBit(count - 1) << 1;
        int totalRounds = Integer.numberOfTrailingZeros(bracketSize);

        Map<Integer, List<MatchSet>> rounds = new HashMap<>();
        List<MatchSet> allSets = new ArrayList<>();

        // Persist from final round down to round 1 so next_winner_set_id FKs always exist.
        for (int round = totalRounds; round >= 1; round--) {
            int matchesInRound = 1 << (totalRounds - round);
            List<MatchSet> nextRound = rounds.get(round + 1);
            List<MatchSet> currentRound = new ArrayList<>(matchesInRound);
            for (int m = 1; m <= matchesInRound; m++) {
                UUID nextSetId = nextRound != null ? nextRound.get((m - 1) / 2).getId() : null;
                Short nextSlot = nextRound != null ? (short) (m % 2 == 1 ? 1 : 2) : null;
                currentRound.add(new MatchSet(
                        UUID.randomUUID(),
                        tournament.getId(),
                        tournament.getOrganizationId(),
                        BracketSide.WINNERS,
                        round,
                        m,
                        nextSetId,
                        nextSlot
                ));
            }
            matchSetRepository.saveAll(currentRound);
            rounds.put(round, currentRound);
            allSets.addAll(currentRound);
        }

        Map<UUID, MatchSet> byId = new HashMap<>();
        for (MatchSet s : allSets) {
            byId.put(s.getId(), s);
        }

        List<Integer> seedOrder = buildSeedOrder(bracketSize);
        List<MatchSet> round1 = rounds.get(1);
        Instant now = Instant.now();

        for (int i = 0; i < round1.size(); i++) {
            MatchSet set = round1.get(i);
            UUID p1 = participantForSeed(seededParticipants, seedOrder.get(2 * i));
            UUID p2 = participantForSeed(seededParticipants, seedOrder.get(2 * i + 1));
            set.setPlayer1UserId(p1);
            set.setPlayer2UserId(p2);

            if (p1 != null && p2 != null) {
                set.setStatus(MatchSetStatus.READY);
            } else if (p1 != null || p2 != null) {
                UUID byeWinner = p1 != null ? p1 : p2;
                set.setWinnerUserId(byeWinner);
                set.setStatus(MatchSetStatus.COMPLETED);
                set.setCompletedAt(now);
                if (set.getNextWinnerSetId() != null) {
                    MatchSet nextSet = byId.get(set.getNextWinnerSetId());
                    nextSet.assignPlayerToSlot(set.getNextWinnerSlot(), byeWinner);
                    if (nextSet.getPlayer1UserId() != null && nextSet.getPlayer2UserId() != null) {
                        nextSet.setStatus(MatchSetStatus.READY);
                    }
                }
            }
        }

        return matchSetRepository.saveAll(allSets);
    }

    private List<MatchSet> generateDoubleEliminationBracket(
            Tournament tournament,
            List<TournamentParticipant> seededParticipants) {
        int count = seededParticipants.size();
        int bracketSize = Integer.highestOneBit(count - 1) << 1;
        int wRounds = Integer.numberOfTrailingZeros(bracketSize);
        Instant now = Instant.now();

        MatchSet grandFinal1 = matchSetRepository.save(new MatchSet(
                UUID.randomUUID(),
                tournament.getId(),
                tournament.getOrganizationId(),
                BracketSide.GRAND_FINALS,
                1,
                1,
                null,
                null
        ));

        List<MatchSet> allSets = new ArrayList<>();
        allSets.add(grandFinal1);

        if (bracketSize == 2) {
            MatchSet w1 = new MatchSet(
                    UUID.randomUUID(),
                    tournament.getId(),
                    tournament.getOrganizationId(),
                    BracketSide.WINNERS,
                    1,
                    1,
                    grandFinal1.getId(),
                    (short) 1
            );
            w1.setNextLoserSetId(grandFinal1.getId());
            w1.setNextLoserSlot((short) 2);
            w1.setPlayer1UserId(seededParticipants.get(0).getUserId());
            w1.setPlayer2UserId(seededParticipants.get(1).getUserId());
            w1.setStatus(MatchSetStatus.READY);
            allSets.add(matchSetRepository.save(w1));
            return allSets;
        }

        int lRounds = 2 * (wRounds - 1);
        Map<Integer, List<MatchSet>> losersRounds = new HashMap<>();

        // Persist Losers bracket from final round down to round 1 so FKs exist.
        for (int lr = lRounds; lr >= 1; lr--) {
            int matchesInLR = bracketSize >> (2 + (lr - 1) / 2);
            List<MatchSet> nextLR = losersRounds.get(lr + 1);
            List<MatchSet> currentLR = new ArrayList<>(matchesInLR);
            for (int m = 1; m <= matchesInLR; m++) {
                UUID nextSetId;
                short nextSlot;
                if (lr == lRounds) {
                    nextSetId = grandFinal1.getId();
                    nextSlot = 2;
                } else if (lr % 2 == 1) {
                    nextSetId = nextLR.get(m - 1).getId();
                    nextSlot = 1;
                } else {
                    nextSetId = nextLR.get((m - 1) / 2).getId();
                    nextSlot = (short) (m % 2 == 1 ? 1 : 2);
                }
                currentLR.add(new MatchSet(
                        UUID.randomUUID(),
                        tournament.getId(),
                        tournament.getOrganizationId(),
                        BracketSide.LOSERS,
                        lr,
                        m,
                        nextSetId,
                        nextSlot
                ));
            }
            matchSetRepository.saveAll(currentLR);
            losersRounds.put(lr, currentLR);
            allSets.addAll(currentLR);
        }

        Map<Integer, List<MatchSet>> winnersRounds = new HashMap<>();
        for (int wr = wRounds; wr >= 1; wr--) {
            int matchesInWR = 1 << (wRounds - wr);
            List<MatchSet> nextWR = winnersRounds.get(wr + 1);
            List<MatchSet> currentWR = new ArrayList<>(matchesInWR);
            for (int m = 1; m <= matchesInWR; m++) {
                UUID nextWinnerId = wr == wRounds ? grandFinal1.getId() : nextWR.get((m - 1) / 2).getId();
                Short nextWinnerSlot = wr == wRounds ? (short) 1 : (short) (m % 2 == 1 ? 1 : 2);

                MatchSet set = new MatchSet(
                        UUID.randomUUID(),
                        tournament.getId(),
                        tournament.getOrganizationId(),
                        BracketSide.WINNERS,
                        wr,
                        m,
                        nextWinnerId,
                        nextWinnerSlot
                );
                if (wr == 1) {
                    set.setNextLoserSetId(losersRounds.get(1).get((m - 1) / 2).getId());
                    set.setNextLoserSlot((short) (m % 2 == 1 ? 1 : 2));
                } else {
                    int targetLR = 2 * (wr - 1);
                    int targetIdx = (wr % 2 == 0) ? (matchesInWR - m) : (m - 1);
                    set.setNextLoserSetId(losersRounds.get(targetLR).get(targetIdx).getId());
                    set.setNextLoserSlot((short) 2);
                }
                currentWR.add(set);
            }
            matchSetRepository.saveAll(currentWR);
            winnersRounds.put(wr, currentWR);
            allSets.addAll(currentWR);
        }

        Map<UUID, MatchSet> byId = new HashMap<>();
        for (MatchSet s : allSets) {
            byId.put(s.getId(), s);
        }

        List<Integer> seedOrder = buildSeedOrder(bracketSize);
        List<MatchSet> w1 = winnersRounds.get(1);
        for (int i = 0; i < w1.size(); i++) {
            MatchSet set = w1.get(i);
            UUID p1 = participantForSeed(seededParticipants, seedOrder.get(2 * i));
            UUID p2 = participantForSeed(seededParticipants, seedOrder.get(2 * i + 1));
            set.setPlayer1UserId(p1);
            set.setPlayer2UserId(p2);

            if (p1 != null && p2 != null) {
                set.setStatus(MatchSetStatus.READY);
            } else if (p1 != null || p2 != null) {
                UUID byeWinner = p1 != null ? p1 : p2;
                set.setWinnerUserId(byeWinner);
                set.setStatus(MatchSetStatus.COMPLETED);
                set.setCompletedAt(now);
                byId.get(set.getNextWinnerSetId()).assignPlayerToSlot(set.getNextWinnerSlot(), byeWinner);
            }
        }

        resolvePendingSets(allSets, byId, now);
        return matchSetRepository.saveAll(allSets);
    }

    private static void resolvePendingSets(List<MatchSet> allSets, Map<UUID, MatchSet> byId, Instant now) {
        boolean changed;
        do {
            changed = false;
            for (MatchSet set : allSets) {
                if (set.getStatus() != MatchSetStatus.PENDING) {
                    continue;
                }
                UUID p1 = set.getPlayer1UserId();
                UUID p2 = set.getPlayer2UserId();
                if (p1 != null && p2 != null) {
                    set.setStatus(MatchSetStatus.READY);
                    changed = true;
                    continue;
                }
                if (slotSettled(set, (short) 1, p1, allSets) && slotSettled(set, (short) 2, p2, allSets)) {
                    UUID present = p1 != null ? p1 : p2;
                    set.setStatus(MatchSetStatus.COMPLETED);
                    set.setCompletedAt(now);
                    if (present != null) {
                        set.setWinnerUserId(present);
                        if (set.getNextWinnerSetId() != null) {
                            byId.get(set.getNextWinnerSetId()).assignPlayerToSlot(set.getNextWinnerSlot(), present);
                        }
                    }
                    changed = true;
                }
            }
        } while (changed);
    }

    private static boolean slotSettled(MatchSet target, short slot, UUID currentPlayer, List<MatchSet> allSets) {
        if (currentPlayer != null) {
            return true;
        }
        UUID targetId = target.getId();
        for (MatchSet feeder : allSets) {
            boolean feedsWinner = targetId.equals(feeder.getNextWinnerSetId())
                    && Short.valueOf(slot).equals(feeder.getNextWinnerSlot());
            boolean feedsLoser = targetId.equals(feeder.getNextLoserSetId())
                    && Short.valueOf(slot).equals(feeder.getNextLoserSlot());
            if ((feedsWinner || feedsLoser) && feeder.getStatus() != MatchSetStatus.COMPLETED) {
                return false;
            }
        }
        return true;
    }

    private static Comparator<MatchSet> bracketSetComparator() {
        return Comparator
                .comparingInt((MatchSet s) -> switch (s.getBracketSide()) {
                    case WINNERS -> 0;
                    case LOSERS -> 1;
                    case GRAND_FINALS -> 2;
                })
                .thenComparingInt(MatchSet::getRoundNumber)
                .thenComparingInt(MatchSet::getMatchNumber);
    }

    private static String normalizeStreamUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) {
            throw new BadRequestException("streamEmbedUrl must start with http:// or https://");
        }
        return trimmed;
    }

    private static List<Integer> buildSeedOrder(int bracketSize) {
        List<Integer> order = List.of(1);
        while (order.size() < bracketSize) {
            int nextMax = order.size() * 2 + 1;
            List<Integer> expanded = new ArrayList<>(order.size() * 2);
            for (int seed : order) {
                expanded.add(seed);
                expanded.add(nextMax - seed);
            }
            order = expanded;
        }
        return order;
    }

    private static UUID participantForSeed(List<TournamentParticipant> seeded, int seed) {
        return seed <= seeded.size() ? seeded.get(seed - 1).getUserId() : null;
    }

    private void validateCharactersBelongToGame(UUID gameId, List<GameResultInput> games) {
        Set<UUID> characterIds = new HashSet<>();
        for (GameResultInput game : games) {
            characterIds.add(game.p1CharacterId());
            characterIds.add(game.p2CharacterId());
        }
        long validCount = characterRepository.countByGameIdAndIdIn(gameId, characterIds);
        if (validCount != characterIds.size()) {
            throw new BadRequestException("One or more characters do not belong to the tournament game");
        }
    }

    private static ScoreTally tallyGames(List<GameResultInput> games, UUID p1, UUID p2) {
        short p1Score = 0;
        short p2Score = 0;
        for (GameResultInput game : games) {
            if (p1.equals(game.winnerUserId())) {
                p1Score++;
            } else if (p2.equals(game.winnerUserId())) {
                p2Score++;
            } else {
                throw new BadRequestException("Game winner must be one of the set players");
            }
        }
        if (p1Score == p2Score) {
            throw new BadRequestException("Match set must have a single winner (no ties)");
        }
        return new ScoreTally(p1Score, p2Score);
    }

    private List<MatchGame> saveGames(UUID setId, UUID orgId, List<GameResultInput> inputs) {
        List<MatchGame> entities = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            GameResultInput g = inputs.get(i);
            entities.add(new MatchGame(
                    null,
                    setId,
                    orgId,
                    (short) (i + 1),
                    g.p1CharacterId(),
                    g.p2CharacterId(),
                    g.winnerUserId()
            ));
        }
        return matchGameRepository.saveAll(entities);
    }

    private void advanceWinnerOrCompleteTournament(Tournament tournament, MatchSet completedSet, UUID winnerId) {
        UUID loserId = winnerId.equals(completedSet.getPlayer1UserId())
                ? completedSet.getPlayer2UserId()
                : completedSet.getPlayer1UserId();

        if (completedSet.getBracketSide() == BracketSide.GRAND_FINALS) {
            if (completedSet.getRoundNumber() == 1 && winnerId.equals(completedSet.getPlayer2UserId())) {
                MatchSet resetSet = new MatchSet(
                        UUID.randomUUID(),
                        tournament.getId(),
                        tournament.getOrganizationId(),
                        BracketSide.GRAND_FINALS,
                        2,
                        1,
                        null,
                        null
                );
                resetSet.setPlayer1UserId(completedSet.getPlayer1UserId());
                resetSet.setPlayer2UserId(completedSet.getPlayer2UserId());
                resetSet.setStatus(MatchSetStatus.READY);
                matchSetRepository.save(resetSet);
                return;
            }
            tournament.setStatus(TournamentStatus.COMPLETED);
            tournamentRepository.save(tournament);
            return;
        }

        if (completedSet.getNextWinnerSetId() == null) {
            tournament.setStatus(TournamentStatus.COMPLETED);
            tournamentRepository.save(tournament);
            return;
        }

        if (tournament.getBracketFormat() == BracketFormat.SINGLE_ELIMINATION) {
            MatchSet nextSet = matchSetRepository
                    .findByIdAndTournamentIdAndOrganizationId(
                            completedSet.getNextWinnerSetId(),
                            tournament.getId(),
                            tournament.getOrganizationId())
                    .orElseThrow(() -> new IllegalStateException("Next bracket set missing"));
            nextSet.assignPlayerToSlot(completedSet.getNextWinnerSlot(), winnerId);
            if (nextSet.getPlayer1UserId() != null && nextSet.getPlayer2UserId() != null) {
                nextSet.setStatus(MatchSetStatus.READY);
            }
            matchSetRepository.save(nextSet);
            return;
        }

        List<MatchSet> allSets = matchSetRepository
                .findAllByTournamentIdAndOrganizationIdOrderByRoundNumberAscMatchNumberAsc(
                        tournament.getId(), tournament.getOrganizationId());
        Map<UUID, MatchSet> byId = new HashMap<>();
        for (MatchSet s : allSets) {
            byId.put(s.getId(), s);
        }

        MatchSet nextWinner = byId.get(completedSet.getNextWinnerSetId());
        if (nextWinner == null) {
            throw new IllegalStateException("Next winner bracket set missing");
        }
        nextWinner.assignPlayerToSlot(completedSet.getNextWinnerSlot(), winnerId);

        if (completedSet.getNextLoserSetId() != null) {
            MatchSet nextLoser = byId.get(completedSet.getNextLoserSetId());
            if (nextLoser == null) {
                throw new IllegalStateException("Next loser bracket set missing");
            }
            nextLoser.assignPlayerToSlot(completedSet.getNextLoserSlot(), loserId);
        }

        resolvePendingSets(allSets, byId, Instant.now());
        matchSetRepository.saveAll(allSets);
    }

    private Integer findSeed(UUID tournamentId, UUID orgId, UUID userId) {
        return participantRepository
                .findByTournamentIdAndOrganizationIdAndUserId(tournamentId, orgId, userId)
                .map(TournamentParticipant::getSeedNumber)
                .orElse(null);
    }

    private record ScoreTally(short p1Score, short p2Score) {
    }
}
