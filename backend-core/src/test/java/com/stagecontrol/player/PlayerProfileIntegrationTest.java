package com.stagecontrol.player;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PlayerProfileIntegrationTest {

    private static final byte[] VALID_1X1_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private S3Client s3Client;

    @Value("${app.s3.bucket}")
    private String bucket;

    private final List<String> uploadedObjectKeys = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (String key : uploadedObjectKeys) {
            try {
                s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
            } catch (RuntimeException ignored) {
            }
        }
        uploadedObjectKeys.clear();

        jdbcTemplate.update(
                "DELETE FROM player_characters WHERE user_id IN (SELECT id FROM users WHERE email LIKE 'player-test-%@stagecontrol.local')");
        jdbcTemplate.update(
                "DELETE FROM player_profiles WHERE user_id IN (SELECT id FROM users WHERE email LIKE 'player-test-%@stagecontrol.local')");
        jdbcTemplate.update("DELETE FROM users WHERE email LIKE 'player-test-%@stagecontrol.local'");
    }

    @Test
    void profileCharactersAvatarUploadAndPublicDirectoryFilteringWorkEndToEnd() throws Exception {
        JsonNode games = objectMapper.readTree(mockMvc.perform(get("/api/v1/games"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        UUID sf6Id = null;
        UUID sf4Id = null;
        for (JsonNode g : games) {
            if ("sf6".equals(g.get("slug").asText())) {
                sf6Id = UUID.fromString(g.get("id").asText());
            } else if ("sf4".equals(g.get("slug").asText())) {
                sf4Id = UUID.fromString(g.get("id").asText());
            }
        }
        assertThat(sf6Id).isNotNull();
        assertThat(sf4Id).isNotNull();

        JsonNode sf6Chars = objectMapper.readTree(mockMvc.perform(get("/api/v1/games/{gameId}/characters", sf6Id))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        JsonNode sf4Chars = objectMapper.readTree(mockMvc.perform(get("/api/v1/games/{gameId}/characters", sf4Id))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        UUID sf6Char1 = UUID.fromString(sf6Chars.get(0).get("id").asText());
        UUID sf6Char2 = UUID.fromString(sf6Chars.get(1).get("id").asText());
        UUID sf4Char1 = UUID.fromString(sf4Chars.get(0).get("id").asText());

        String suffix = UUID.randomUUID().toString().substring(0, 6);
        UserAuth playerA = registerUser("player-test-a-" + suffix + "@stagecontrol.local", "PlayerA_" + suffix);
        UserAuth playerB = registerUser("player-test-b-" + suffix + "@stagecontrol.local", "PlayerB_" + suffix);

        mockMvc.perform(put("/api/v1/players/me/profile")
                        .header(HttpHeaders.AUTHORIZATION, bearer(playerA.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "countryCode": "es",
                                  "teamTag": "SC",
                                  "bio": "SF6 competitor"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.countryCode").value("ES"))
                .andExpect(jsonPath("$.teamTag").value("SC"));

        // Reject character belonging to a different game
        mockMvc.perform(put("/api/v1/players/me/characters")
                        .header(HttpHeaders.AUTHORIZATION, bearer(playerA.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "gameId": "%s",
                                  "characters": [{"characterId": "%s", "affinity": "MAIN"}]
                                }
                                """.formatted(sf6Id, sf4Char1)))
                .andExpect(status().isBadRequest());

        // Assign MAIN and POCKET for SF6
        mockMvc.perform(put("/api/v1/players/me/characters")
                        .header(HttpHeaders.AUTHORIZATION, bearer(playerA.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "gameId": "%s",
                                  "characters": [
                                    {"characterId": "%s", "affinity": "MAIN"},
                                    {"characterId": "%s", "affinity": "POCKET"}
                                  ]
                                }
                                """.formatted(sf6Id, sf6Char1, sf6Char2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.characters.length()").value(2));

        // Reject spoofed non-PNG payload
        MockMultipartFile badFile = new MockMultipartFile(
                "file", "evil.png", "image/png", "not-a-real-png".getBytes());
        mockMvc.perform(multipart("/api/v1/players/me/avatar")
                        .file(badFile)
                        .header(HttpHeaders.AUTHORIZATION, bearer(playerA.token())))
                .andExpect(status().isBadRequest());

        // Upload valid PNG avatar to MinIO/S3
        MockMultipartFile pngFile = new MockMultipartFile(
                "file", "avatar.png", "image/png", VALID_1X1_PNG);
        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/players/me/avatar")
                        .file(pngFile)
                        .header(HttpHeaders.AUTHORIZATION, bearer(playerA.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").isNotEmpty())
                .andReturn();

        String avatarUrl = objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .get("avatarUrl").asText();
        assertThat(avatarUrl).contains("/avatars/" + playerA.userId() + "/");

        String storedKey = jdbcTemplate.queryForObject(
                "SELECT avatar_object_key FROM player_profiles WHERE user_id = ?",
                String.class,
                playerA.userId());
        assertThat(storedKey).isNotBlank();
        uploadedObjectKeys.add(storedKey);

        HeadObjectResponse head = s3Client.headObject(HeadObjectRequest.builder()
                .bucket(bucket)
                .key(storedKey)
                .build());
        assertThat(head.contentLength()).isEqualTo(VALID_1X1_PNG.length);

        // Public directory filters without JWT
        mockMvc.perform(get("/api/v1/players")
                        .param("q", "PlayerA_" + suffix)
                        .param("country", "ES")
                        .param("gameId", sf6Id.toString())
                        .param("characterId", sf6Char1.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].userId").value(playerA.userId().toString()));

        mockMvc.perform(get("/api/v1/players/{userId}", playerB.userId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gamerTag").value("PlayerB_" + suffix))
                .andExpect(jsonPath("$.avatarUrl").isEmpty());
    }

    private UserAuth registerUser(String email, String gamerTag) throws Exception {
        MvcResult res = mockMvc.perform(get("/api/v1/games"))
                .andReturn();
        assertThat(res.getResponse().getStatus()).isEqualTo(200);
        MvcResult reg = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"StrongPassword123!\",\"gamerTag\":\"%s\"}"
                                .formatted(email, gamerTag)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(reg.getResponse().getContentAsString());
        return new UserAuth(UUID.fromString(json.get("user").get("id").asText()), json.get("accessToken").asText());
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private record UserAuth(UUID userId, String token) {
    }
}
