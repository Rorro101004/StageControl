package com.stagecontrol.tournament;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stagecontrol.events.BracketLiveEvent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BracketSseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private RedisMessageListenerContainer listenerContainer;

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
        jdbcTemplate.update("DELETE FROM users WHERE email LIKE 'sse-test-%@stagecontrol.local'");
    }

    @Test
    void publicSseEndpointConnectsAndPubSubReceivesLiveBracketEvents() throws Exception {
        JsonNode games = objectMapper.readTree(mockMvc.perform(get("/api/v1/games"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        UUID sf6Id = UUID.fromString(games.get(0).get("id").asText());
        JsonNode chars = objectMapper.readTree(mockMvc.perform(get("/api/v1/games/{gameId}/characters", sf6Id))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        UUID c1 = UUID.fromString(chars.get(0).get("id").asText());
        UUID c2 = UUID.fromString(chars.get(1).get("id").asText());

        String suffix = UUID.randomUUID().toString().substring(0, 6);
        UserAuth p1 = registerUser("sse-test-1-" + suffix + "@stagecontrol.local", "SSE_P1_" + suffix);
        UserAuth p2 = registerUser("sse-test-2-" + suffix + "@stagecontrol.local", "SSE_P2_" + suffix);

        MvcResult orgRes = mockMvc.perform(post("/api/v1/organizations")
                        .header(HttpHeaders.AUTHORIZATION, bearer(p1.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\":\"sse-org-" + suffix + "\",\"name\":\"SSE Org\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID orgId = UUID.fromString(objectMapper.readTree(orgRes.getResponse().getContentAsString()).get("id").asText());
        createdOrgIds.add(orgId);

        MvcResult tRes = mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments", orgId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(p1.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gameId\":\"%s\",\"name\":\"SSE Cup\",\"bestOf\":3}".formatted(sf6Id)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID tournamentId = UUID.fromString(objectMapper.readTree(tRes.getResponse().getContentAsString()).get("id").asText());

        // Public SSE connection without JWT
        MvcResult sseRes = mockMvc.perform(get("/api/v1/tournaments/{tId}/stream", tournamentId))
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted())
                .andReturn();
        assertThat(sseRes.getResponse().getContentAsString()).contains("event:connected");

        // Listen on Redis Pub/Sub channel for TOURNAMENT_STARTED and MATCH_COMPLETED
        CountDownLatch latch = new CountDownLatch(2);
        List<String> receivedPayloads = new CopyOnWriteArrayList<>();
        MessageListener listener = (msg, pattern) -> {
            receivedPayloads.add(new String(msg.getBody(), StandardCharsets.UTF_8));
            latch.countDown();
        };
        String channel = BracketLiveEvent.channelFor(orgId, tournamentId);
        listenerContainer.addMessageListener(listener, ChannelTopic.of(channel));

        try {
            mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/open-registration", orgId, tournamentId)
                            .header(HttpHeaders.AUTHORIZATION, bearer(p1.token())))
                    .andExpect(status().isOk());

            for (int i = 0; i < 2; i++) {
                UserAuth p = i == 0 ? p1 : p2;
                mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/participants", orgId, tournamentId)
                                .header(HttpHeaders.AUTHORIZATION, bearer(p.token())))
                        .andExpect(status().isCreated());
                mockMvc.perform(patch("/api/v1/organizations/{orgId}/tournaments/{tId}/participants/{uId}/check-in",
                                orgId, tournamentId, p.userId())
                                .header(HttpHeaders.AUTHORIZATION, bearer(p1.token()))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"seedNumber\":" + (i + 1) + "}"))
                        .andExpect(status().isOk());
            }

            List<MapRecord<String, Object, Object>> beforeStream = readAllStreamRecords();
            int initialCount = beforeStream.size();

            JsonNode sets = objectMapper.readTree(mockMvc.perform(
                            post("/api/v1/organizations/{orgId}/tournaments/{tId}/start", orgId, tournamentId)
                                    .header(HttpHeaders.AUTHORIZATION, bearer(p1.token())))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString());

            UUID setId = UUID.fromString(sets.get(0).get("id").asText());
            mockMvc.perform(post("/api/v1/organizations/{orgId}/tournaments/{tId}/sets/{setId}/result",
                            orgId, tournamentId, setId)
                            .header(HttpHeaders.AUTHORIZATION, bearer(p1.token()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "games": [
                                        {"p1CharacterId": "%s", "p2CharacterId": "%s", "winnerUserId": "%s"},
                                        {"p1CharacterId": "%s", "p2CharacterId": "%s", "winnerUserId": "%s"}
                                      ]
                                    }
                                    """.formatted(c1, c2, p1.userId(), c1, c2, p1.userId())))
                    .andExpect(status().isOk());

            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(receivedPayloads).anySatisfy(p -> assertThat(p).contains("\"TOURNAMENT_STARTED\""));
            assertThat(receivedPayloads).anySatisfy(p -> assertThat(p).contains("\"MATCH_COMPLETED\""));

            List<MapRecord<String, Object, Object>> afterStream = readAllStreamRecords();
            if (afterStream.size() > initialCount) {
                for (MapRecord<String, Object, Object> rec : afterStream.subList(initialCount, afterStream.size())) {
                    publishedRecordIds.add(rec.getId().getValue());
                }
            }
        } finally {
            listenerContainer.removeMessageListener(listener);
        }
    }

    private UserAuth registerUser(String email, String gamerTag) throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"StrongPassword123!\",\"gamerTag\":\"%s\"}"
                                .formatted(email, gamerTag)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(reg.getResponse().getContentAsString());
        return new UserAuth(UUID.fromString(json.get("user").get("id").asText()), json.get("accessToken").asText());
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
