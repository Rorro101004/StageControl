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
class TournamentFlowIntegrationTest {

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

        if (!createdOrgIds.isEmpty()) {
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
        }
        jdbcTemplate.update("DELETE FROM users WHERE email LIKE 'tourney-test-%@stagecontrol.local'");
    }

    @Test
    void fullSingleEliminationTournamentPublishesMatchCompletedEventsAndEnforcesTenantIsolation() throws Exception {
        // 1. Public catalog verification
        MvcResult gamesRes = mockMvc.perform(get("/api/v1/games"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode games = objectMapper.readTree(gamesRes.getResponse().getContentAsString());
        assertThat(games).hasSize(2);

        UUID sf6Id = null;
        for (JsonNode g : games) {
            if ("sf6".equals(g.get("slug").asText())) {
                sf6Id = UUID.fromString(g.get("id").asText());
            }
        }
        assertThat(sf6Id).isNotNull();

        MvcResult charsRes = mockMvc.perform(get("/api/v1/games/{gameId}/characters", sf6Id))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode chars = objectMapper.readTree(charsRes.getResponse().getContentAsString());
        assertThat(chars).hasSize(8);
        UUID charP1 = UUID.fromString(chars.get(0).get("id").asText());
        UUID charP2 = UUID.fromString(chars.get(1).get("id").asText());

        // 2. Register 4 users: OrgA admin, OrgA staff (also player2), player3, and OrgB admin
        UserAuth orgAAdmin = registerUser("tourney-test-admin-a@stagecontrol.local", "AdminA_FGC");
        UserAuth staffAndP2 = registerUser("tourney-test-p2@stagecontrol.local", "StaffP2_FGC");
        UserAuth player3 = registerUser("tourney-test-p3@stagecontrol.local", "Player3_FGC");
        UserAuth orgBAdmin = registerUser("tourney-test-admin-b@stagecontrol.local", "AdminB_FGC");

        // 3. Create Org A and Org B, assign STAFF in Org A
        UUID orgA = createOrganization(orgAAdmin.token(), "fgc-org-a-" + UUID.randomUUID().toString().substring(0, 6), "FGC Org A");
        UUID orgB = createOrganization(orgBAdmin.token(), "fgc-org-b-" + UUID.randomUUID().toString().substring(0, 6), "FGC Org B");
        createdOrgIds.add(orgA);
        createdOrgIds.add(orgB);

        mockMvc.perform(post("/api/v1/organizations/{orgId}/members", orgA)
                        .header(HttpHeaders.AUTHORIZATION, bearer(orgAAdmin.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + staffAndP2.userId() + "\",\"role\":\"STAFF\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STAFF"));

        // 4. Reject DOUBLE_ELIMINATION in Hito 1 (fgc-scope-guard)
        mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments", orgA)
                        .header(HttpHeaders.AUTHORIZATION, bearer(orgAAdmin.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "gameId": "%s",
                                  "name": "Deferred Double Elim",
                                  "bracketFormat": "DOUBLE_ELIMINATION",
                                  "bestOf": 3
                                }
                                """.formatted(sf6Id)))
                .andExpect(status().isBadRequest());

        // 5. Create SINGLE_ELIMINATION tournament in Org A
        MvcResult tournamentRes = mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments", orgA)
                        .header(HttpHeaders.AUTHORIZATION, bearer(orgAAdmin.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "gameId": "%s",
                                  "name": "StageControl Open SF6",
                                  "bestOf": 3
                                }
                                """.formatted(sf6Id)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        UUID tournamentId = UUID.fromString(
                objectMapper.readTree(tournamentRes.getResponse().getContentAsString()).get("id").asText());

        // Tenant isolation checks: Org B admin gets 403 on Org A mutations and 404 when querying Org A tournament under Org B
        mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/open-registration", orgA, tournamentId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(orgBAdmin.token())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/organizations/{orgId}/tournaments/{tId}", orgB, tournamentId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(orgBAdmin.token())))
                .andExpect(status().isNotFound());

        // 6. Open registration, register 3 players, and check them in
        mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/open-registration", orgA, tournamentId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(orgAAdmin.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REGISTRATION"));

        for (UserAuth player : List.of(orgAAdmin, staffAndP2, player3)) {
            mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/participants", orgA, tournamentId)
                            .header(HttpHeaders.AUTHORIZATION, bearer(player.token())))
                    .andExpect(status().isCreated());
        }

        checkIn(orgA, tournamentId, orgAAdmin.userId(), 1, staffAndP2.token());
        checkIn(orgA, tournamentId, staffAndP2.userId(), 2, staffAndP2.token());
        checkIn(orgA, tournamentId, player3.userId(), 3, staffAndP2.token());

        // 7. Start tournament -> 3 players => 4-slot bracket (Round 1: 2 sets with 1 bye, Round 2: 1 final)
        MvcResult startRes = mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/start", orgA, tournamentId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(orgAAdmin.token())))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode sets = objectMapper.readTree(startRes.getResponse().getContentAsString());
        assertThat(sets).hasSize(3);

        UUID round1ReadySetId = null;
        UUID finalSetId = null;
        for (JsonNode s : sets) {
            int round = s.get("roundNumber").asInt();
            String status = s.get("status").asText();
            if (round == 1 && "READY".equals(status)) {
                round1ReadySetId = UUID.fromString(s.get("id").asText());
            } else if (round == 2) {
                finalSetId = UUID.fromString(s.get("id").asText());
                assertThat(s.get("player1UserId").asText()).isEqualTo(orgAAdmin.userId().toString());
            }
        }
        assertThat(round1ReadySetId).isNotNull();
        assertThat(finalSetId).isNotNull();

        List<MapRecord<String, Object, Object>> beforeStream = readAllStreamRecords();
        int initialCount = beforeStream.size();

        // 8. STAFF reports Round 1 match result (staffAndP2 beats player3 2-1)
        mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/sets/{setId}/result",
                        orgA, tournamentId, round1ReadySetId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffAndP2.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "games": [
                                    {"p1CharacterId": "%s", "p2CharacterId": "%s", "winnerUserId": "%s"},
                                    {"p1CharacterId": "%s", "p2CharacterId": "%s", "winnerUserId": "%s"},
                                    {"p1CharacterId": "%s", "p2CharacterId": "%s", "winnerUserId": "%s"}
                                  ]
                                }
                                """.formatted(
                                charP1, charP2, staffAndP2.userId(),
                                charP1, charP2, player3.userId(),
                                charP1, charP2, staffAndP2.userId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.player1Score").value(2))
                .andExpect(jsonPath("$.player2Score").value(1))
                .andExpect(jsonPath("$.winnerUserId").value(staffAndP2.userId().toString()));

        // 9. Report Final match result (orgAAdmin beats staffAndP2 2-0) -> tournament COMPLETED
        mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/sets/{setId}/result",
                        orgA, tournamentId, finalSetId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(orgAAdmin.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "games": [
                                    {"p1CharacterId": "%s", "p2CharacterId": "%s", "winnerUserId": "%s"},
                                    {"p1CharacterId": "%s", "p2CharacterId": "%s", "winnerUserId": "%s"}
                                  ]
                                }
                                """.formatted(
                                charP2, charP1, orgAAdmin.userId(),
                                charP2, charP1, orgAAdmin.userId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.winnerUserId").value(orgAAdmin.userId().toString()));

        mockMvc.perform(get("/api/v1/organizations/{orgId}/tournaments/{tId}", orgA, tournamentId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(orgAAdmin.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // 10. Verify 2 MATCH_COMPLETED events in Redis Stream (bye must NOT emit an event)
        List<MapRecord<String, Object, Object>> afterStream = readAllStreamRecords();
        assertThat(afterStream).hasSize(initialCount + 2);

        List<MapRecord<String, Object, Object>> newRecords = afterStream.subList(initialCount, afterStream.size());
        for (MapRecord<String, Object, Object> rec : newRecords) {
            publishedRecordIds.add(rec.getId().getValue());
        }

        JsonNode firstEvent = objectMapper.readTree(newRecords.get(0).getValue().get("payload").toString());
        assertThat(firstEvent.get("event_type").asText()).isEqualTo("MATCH_COMPLETED");
        assertThat(firstEvent.get("schema_version").asInt()).isEqualTo(1);
        assertThat(firstEvent.get("organization_id").asText()).isEqualTo(orgA.toString());
        assertThat(firstEvent.get("payload").get("set_id").asText()).isEqualTo(round1ReadySetId.toString());
        assertThat(firstEvent.get("payload").get("player1_score").asInt()).isEqualTo(2);
        assertThat(firstEvent.get("payload").get("player2_score").asInt()).isEqualTo(1);
        assertThat(firstEvent.get("payload").get("player1_seed").asInt()).isEqualTo(2);
        assertThat(firstEvent.get("payload").get("player2_seed").asInt()).isEqualTo(3);
        assertThat(firstEvent.get("payload").get("games")).hasSize(3);
        assertThat(firstEvent.get("payload").get("games").get(0).get("p1_character_id").asText())
                .isEqualTo(charP1.toString());
    }

    private UserAuth registerUser(String email, String gamerTag) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "StrongPassword123!",
                                  "gamerTag": "%s"
                                }
                                """.formatted(email, gamerTag)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return new UserAuth(
                UUID.fromString(json.get("user").get("id").asText()),
                json.get("accessToken").asText());
    }

    private UUID createOrganization(String token, String slug, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/organizations")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "slug": "%s",
                                  "name": "%s"
                                }
                                """.formatted(slug, name)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
    }

    private void checkIn(UUID orgId, UUID tournamentId, UUID userId, int seed, String staffToken) throws Exception {
        mockMvc.perform(patch("/api/v1/organizations/{orgId}/tournaments/{tId}/participants/{uId}/check-in",
                        orgId, tournamentId, userId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seedNumber\":" + seed + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkedIn").value(true));
    }

    private List<MapRecord<String, Object, Object>> readAllStreamRecords() {
        List<MapRecord<String, Object, Object>> records =
                stringRedisTemplate.opsForStream().range(matchEventsStream, Range.unbounded());
        return records != null ? records : List.of();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private record UserAuth(UUID userId, String token) {
    }
}
