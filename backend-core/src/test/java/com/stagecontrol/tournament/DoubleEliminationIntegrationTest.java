package com.stagecontrol.tournament;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class DoubleEliminationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Value("${app.redis.match-events-stream}")
    private String matchEventsStream;

    private final List<UUID> createdOrgIds = new ArrayList<>();
    private final List<String> publishedRecordIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (String recordId : publishedRecordIds) {
            stringRedisTemplate.opsForStream().delete(matchEventsStream, recordId);
        }
        publishedRecordIds.clear();

        for (UUID orgId : createdOrgIds) {
            jdbcTemplate.update(
                    "UPDATE match_sets SET next_winner_set_id = NULL, next_loser_set_id = NULL WHERE organization_id = ?",
                    orgId);
            jdbcTemplate.update("DELETE FROM match_games WHERE organization_id = ?", orgId);
            jdbcTemplate.update("DELETE FROM match_sets WHERE organization_id = ?", orgId);
            jdbcTemplate.update("DELETE FROM tournament_participants WHERE organization_id = ?", orgId);
            jdbcTemplate.update("DELETE FROM tournaments WHERE organization_id = ?", orgId);
            jdbcTemplate.update("DELETE FROM organization_memberships WHERE organization_id = ?", orgId);
            jdbcTemplate.update("DELETE FROM organizations WHERE id = ?", orgId);
        }
        createdOrgIds.clear();
        jdbcTemplate.update("DELETE FROM users WHERE email LIKE 'de-test-%@stagecontrol.local'");
    }

    @Test
    void threePlayersDoubleEliminationResolvesLosersByeAndGrandFinalsReset() throws Exception {
        CatalogIds catalog = loadSf6Catalog();
        UserAuth p1 = registerUser("de-test-p1@stagecontrol.local", "DE_P1_" + shortId());
        UserAuth p2 = registerUser("de-test-p2@stagecontrol.local", "DE_P2_" + shortId());
        UserAuth p3 = registerUser("de-test-p3@stagecontrol.local", "DE_P3_" + shortId());

        UUID orgId = createOrganization(p1.token(), "de-org-" + shortId(), "DE Org");
        createdOrgIds.add(orgId);

        UUID tournamentId = createDoubleElimTournament(
                p1.token(), orgId, catalog.gameId(), "DE Open 3P", "https://twitch.tv/stagecontrol_init");

        mockMvc.perform(patch("/api/v1/organizations/{orgId}/tournaments/{tId}/stream-url", orgId, tournamentId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(p1.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"streamEmbedUrl\":\"https://twitch.tv/stagecontrol_live\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.streamEmbedUrl").value("https://twitch.tv/stagecontrol_live"));

        openAndCheckIn(p1.token(), orgId, tournamentId, List.of(p1, p2, p3));

        List<MapRecord<String, Object, Object>> beforeStream = readAllStreamRecords();
        int initialCount = beforeStream.size();

        JsonNode initialSets = startTournament(p1.token(), orgId, tournamentId);
        assertThat(initialSets).hasSize(6);

        JsonNode w1m2 = findSet(initialSets, "WINNERS", 1, 2);
        JsonNode l1m1 = findSet(initialSets, "LOSERS", 1, 1);
        assertThat(w1m2.get("status").asText()).isEqualTo("READY");
        assertThat(w1m2.get("nextLoserSetId").asText()).isEqualTo(l1m1.get("id").asText());
        assertThat(w1m2.get("nextLoserSlot").asInt()).isEqualTo(2);

        // W1M2: p2 beats p3 -> p3 drops to L1M1 and auto-advances via bye to L2M1 slot 1
        reportSet(p1.token(), orgId, tournamentId, UUID.fromString(w1m2.get("id").asText()),
                catalog.char1(), catalog.char2(), p2.userId());

        JsonNode afterW1 = fetchSetsPublic(orgId, tournamentId);
        assertThat(findSet(afterW1, "LOSERS", 1, 1).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(findSet(afterW1, "LOSERS", 1, 1).get("winnerUserId").asText()).isEqualTo(p3.userId().toString());
        JsonNode w2m1 = findSet(afterW1, "WINNERS", 2, 1);
        assertThat(w2m1.get("status").asText()).isEqualTo("READY");

        // W2M1: p1 beats p2 -> p1 to GF1 slot 1, p2 to L2M1 slot 2
        reportSet(p1.token(), orgId, tournamentId, UUID.fromString(w2m1.get("id").asText()),
                catalog.char1(), catalog.char2(), p1.userId());

        JsonNode afterW2 = fetchSetsPublic(orgId, tournamentId);
        JsonNode l2m1 = findSet(afterW2, "LOSERS", 2, 1);
        assertThat(l2m1.get("status").asText()).isEqualTo("READY");

        // L2M1: p2 beats p3 -> p2 advances to GF1 slot 2
        reportSet(p1.token(), orgId, tournamentId, UUID.fromString(l2m1.get("id").asText()),
                catalog.char1(), catalog.char2(), p2.userId());

        JsonNode afterL2 = fetchSetsPublic(orgId, tournamentId);
        JsonNode gf1 = findSet(afterL2, "GRAND_FINALS", 1, 1);
        assertThat(gf1.get("status").asText()).isEqualTo("READY");
        assertThat(gf1.get("player1UserId").asText()).isEqualTo(p1.userId().toString());
        assertThat(gf1.get("player2UserId").asText()).isEqualTo(p2.userId().toString());

        // GF1: Losers champion (p2, slot 2) wins -> triggers on-demand GF2 Reset
        reportSet(p1.token(), orgId, tournamentId, UUID.fromString(gf1.get("id").asText()),
                catalog.char1(), catalog.char2(), p2.userId());

        mockMvc.perform(get("/api/v1/organizations/{orgId}/tournaments/{tId}", orgId, tournamentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        JsonNode afterGf1 = fetchSetsPublic(orgId, tournamentId);
        JsonNode gf2 = findSet(afterGf1, "GRAND_FINALS", 2, 1);
        assertThat(gf2.get("status").asText()).isEqualTo("READY");

        // GF2 Reset: p2 wins tournament
        reportSet(p1.token(), orgId, tournamentId, UUID.fromString(gf2.get("id").asText()),
                catalog.char1(), catalog.char2(), p2.userId());

        mockMvc.perform(get("/api/v1/organizations/{orgId}/tournaments/{tId}", orgId, tournamentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // 5 played matches (W1M1 and L1M1 byes must NOT emit stream events)
        List<MapRecord<String, Object, Object>> afterStream = readAllStreamRecords();
        assertThat(afterStream).hasSize(initialCount + 5);
        for (MapRecord<String, Object, Object> rec : afterStream.subList(initialCount, afterStream.size())) {
            publishedRecordIds.add(rec.getId().getValue());
        }
    }

    @Test
    void fourPlayersDoubleEliminationCompletesWithoutResetWhenWinnersChampionWins() throws Exception {
        CatalogIds catalog = loadSf6Catalog();
        UserAuth p1 = registerUser("de-test-4p-1@stagecontrol.local", "DE4_P1_" + shortId());
        UserAuth p2 = registerUser("de-test-4p-2@stagecontrol.local", "DE4_P2_" + shortId());
        UserAuth p3 = registerUser("de-test-4p-3@stagecontrol.local", "DE4_P3_" + shortId());
        UserAuth p4 = registerUser("de-test-4p-4@stagecontrol.local", "DE4_P4_" + shortId());

        UUID orgId = createOrganization(p1.token(), "de-org4-" + shortId(), "DE Org 4P");
        createdOrgIds.add(orgId);

        UUID tournamentId = createDoubleElimTournament(p1.token(), orgId, catalog.gameId(), "DE Open 4P", null);
        openAndCheckIn(p1.token(), orgId, tournamentId, List.of(p1, p2, p3, p4));

        List<MapRecord<String, Object, Object>> beforeStream = readAllStreamRecords();
        int initialCount = beforeStream.size();

        JsonNode sets = startTournament(p1.token(), orgId, tournamentId);
        // W1M1 (p1 vs p4 -> p1), W1M2 (p2 vs p3 -> p2)
        reportSet(p1.token(), orgId, tournamentId, UUID.fromString(findSet(sets, "WINNERS", 1, 1).get("id").asText()),
                catalog.char1(), catalog.char2(), p1.userId());
        reportSet(p1.token(), orgId, tournamentId, UUID.fromString(findSet(sets, "WINNERS", 1, 2).get("id").asText()),
                catalog.char1(), catalog.char2(), p2.userId());

        // W2M1 (p1 vs p2 -> p1), L1M1 (p4 vs p3 -> p3)
        JsonNode midSets = fetchSetsPublic(orgId, tournamentId);
        reportSet(p1.token(), orgId, tournamentId, UUID.fromString(findSet(midSets, "WINNERS", 2, 1).get("id").asText()),
                catalog.char1(), catalog.char2(), p1.userId());
        reportSet(p1.token(), orgId, tournamentId, UUID.fromString(findSet(midSets, "LOSERS", 1, 1).get("id").asText()),
                catalog.char1(), catalog.char2(), p3.userId());

        // L2M1 (p3 vs p2 -> p2)
        JsonNode l2Sets = fetchSetsPublic(orgId, tournamentId);
        reportSet(p1.token(), orgId, tournamentId, UUID.fromString(findSet(l2Sets, "LOSERS", 2, 1).get("id").asText()),
                catalog.char1(), catalog.char2(), p2.userId());

        // GF1 (p1 Winners champ vs p2 Losers champ -> p1 wins, NO reset)
        JsonNode gfSets = fetchSetsPublic(orgId, tournamentId);
        reportSet(p1.token(), orgId, tournamentId, UUID.fromString(findSet(gfSets, "GRAND_FINALS", 1, 1).get("id").asText()),
                catalog.char1(), catalog.char2(), p1.userId());

        mockMvc.perform(get("/api/v1/organizations/{orgId}/tournaments/{tId}", orgId, tournamentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        JsonNode finalSets = fetchSetsPublic(orgId, tournamentId);
        assertThat(finalSets).hasSize(6);

        List<MapRecord<String, Object, Object>> afterStream = readAllStreamRecords();
        assertThat(afterStream).hasSize(initialCount + 6);
        for (MapRecord<String, Object, Object> rec : afterStream.subList(initialCount, afterStream.size())) {
            publishedRecordIds.add(rec.getId().getValue());
        }
    }

    private CatalogIds loadSf6Catalog() throws Exception {
        JsonNode games = objectMapper.readTree(mockMvc.perform(get("/api/v1/games"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        UUID sf6Id = null;
        for (JsonNode g : games) {
            if ("sf6".equals(g.get("slug").asText())) {
                sf6Id = UUID.fromString(g.get("id").asText());
            }
        }
        assertThat(sf6Id).isNotNull();
        JsonNode chars = objectMapper.readTree(mockMvc.perform(get("/api/v1/games/{gameId}/characters", sf6Id))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        return new CatalogIds(
                sf6Id,
                UUID.fromString(chars.get(0).get("id").asText()),
                UUID.fromString(chars.get(1).get("id").asText())
        );
    }

    private UserAuth registerUser(String email, String gamerTag) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"StrongPassword123!\",\"gamerTag\":\"%s\"}"
                                .formatted(email, gamerTag)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return new UserAuth(UUID.fromString(json.get("user").get("id").asText()), json.get("accessToken").asText());
    }

    private UUID createOrganization(String token, String slug, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/organizations")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\":\"%s\",\"name\":\"%s\"}".formatted(slug, name)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createDoubleElimTournament(
            String token, UUID orgId, UUID gameId, String name, String streamUrl) throws Exception {
        String streamPart = streamUrl != null ? ",\"streamEmbedUrl\":\"" + streamUrl + "\"" : "";
        MvcResult res = mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments", orgId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "gameId": "%s",
                                  "name": "%s",
                                  "bracketFormat": "DOUBLE_ELIMINATION",
                                  "bestOf": 3%s
                                }
                                """.formatted(gameId, name, streamPart)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bracketFormat").value("DOUBLE_ELIMINATION"))
                .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
    }

    private void openAndCheckIn(String adminToken, UUID orgId, UUID tournamentId, List<UserAuth> players)
            throws Exception {
        mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/open-registration", orgId, tournamentId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk());

        for (int i = 0; i < players.size(); i++) {
            UserAuth p = players.get(i);
            mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/participants", orgId, tournamentId)
                            .header(HttpHeaders.AUTHORIZATION, bearer(p.token())))
                    .andExpect(status().isCreated());
            mockMvc.perform(patch("/api/v1/organizations/{orgId}/tournaments/{tId}/participants/{uId}/check-in",
                            orgId, tournamentId, p.userId())
                            .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"seedNumber\":" + (i + 1) + "}"))
                    .andExpect(status().isOk());
        }
    }

    private JsonNode startTournament(String adminToken, UUID orgId, UUID tournamentId) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/start", orgId, tournamentId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode fetchSetsPublic(UUID orgId, UUID tournamentId) throws Exception {
        MvcResult res = mockMvc.perform(get("/api/v1/organizations/{orgId}/tournaments/{tId}/sets", orgId, tournamentId))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private void reportSet(
            String adminToken, UUID orgId, UUID tournamentId, UUID setId, UUID c1, UUID c2, UUID winnerId)
            throws Exception {
        mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/sets/{setId}/result",
                        orgId, tournamentId, setId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "games": [
                                    {"p1CharacterId": "%s", "p2CharacterId": "%s", "winnerUserId": "%s"},
                                    {"p1CharacterId": "%s", "p2CharacterId": "%s", "winnerUserId": "%s"}
                                  ]
                                }
                                """.formatted(c1, c2, winnerId, c1, c2, winnerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.winnerUserId").value(winnerId.toString()));
    }

    private static JsonNode findSet(JsonNode sets, String side, int round, int match) {
        for (JsonNode s : sets) {
            if (side.equals(s.get("bracketSide").asText())
                    && s.get("roundNumber").asInt() == round
                    && s.get("matchNumber").asInt() == match) {
                return s;
            }
        }
        throw new AssertionError("Missing set " + side + " R" + round + " M" + match);
    }

    private List<MapRecord<String, Object, Object>> readAllStreamRecords() {
        List<MapRecord<String, Object, Object>> records =
                stringRedisTemplate.opsForStream().range(matchEventsStream, Range.unbounded());
        return records != null ? records : List.of();
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 6);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private record UserAuth(UUID userId, String token) {
    }

    private record CatalogIds(UUID gameId, UUID char1, UUID char2) {
    }
}
