package com.stagecontrol.identity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanupTestUsers() {
        jdbcTemplate.update("DELETE FROM users WHERE email LIKE 'auth-test-%@stagecontrol.local'");
    }

    @Test
    void registerCreatesUserWithDefaultRoleAndValidJwtForMe() throws Exception {
        String registerBody = """
                {
                  "email": "Auth-Test-One@stagecontrol.local",
                  "password": "StrongPassword123!",
                  "gamerTag": "Daigo_Test1"
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value("auth-test-one@stagecontrol.local"))
                .andExpect(jsonPath("$.user.gamerTag").value("Daigo_Test1"))
                .andExpect(jsonPath("$.user.platformRole").value("USER"))
                .andReturn();

        String storedHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE email = ?",
                String.class,
                "auth-test-one@stagecontrol.local"
        );
        assertThat(storedHash).startsWith("$2");

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = json.get("accessToken").asText();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("auth-test-one@stagecontrol.local"))
                .andExpect(jsonPath("$.gamerTag").value("Daigo_Test1"))
                .andExpect(jsonPath("$.platformRole").value("USER"));
    }

    @Test
    void registerRejectsDuplicateEmailOrGamerTagWithConflict() throws Exception {
        String firstUser = """
                {
                  "email": "auth-test-dup@stagecontrol.local",
                  "password": "StrongPassword123!",
                  "gamerTag": "Tokido_Test"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstUser))
                .andExpect(status().isCreated());

        String duplicateEmail = """
                {
                  "email": "AUTH-TEST-DUP@stagecontrol.local",
                  "password": "StrongPassword123!",
                  "gamerTag": "OtherTag"
                }
                """;
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(duplicateEmail))
                .andExpect(status().isConflict());

        String duplicateTag = """
                {
                  "email": "auth-test-other@stagecontrol.local",
                  "password": "StrongPassword123!",
                  "gamerTag": "tokido_test"
                }
                """;
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(duplicateTag))
                .andExpect(status().isConflict());
    }

    @Test
    void registerRejectsInvalidPayload() throws Exception {
        String invalidBody = """
                {
                  "email": "not-an-email",
                  "password": "123",
                  "gamerTag": "X"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists())
                .andExpect(jsonPath("$.errors.gamerTag").exists());
    }

    @Test
    void loginAuthenticatesValidCredentialsAndRejectsInvalidOnes() throws Exception {
        String registerBody = """
                {
                  "email": "auth-test-login@stagecontrol.local",
                  "password": "StrongPassword123!",
                  "gamerTag": "Punk_Test"
                }
                """;
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isCreated());

        String validLogin = """
                {
                  "email": "auth-test-login@stagecontrol.local",
                  "password": "StrongPassword123!"
                }
                """;
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validLogin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.gamerTag").value("Punk_Test"));

        String wrongPassword = """
                {
                  "email": "auth-test-login@stagecontrol.local",
                  "password": "WrongPassword!"
                }
                """;
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(wrongPassword))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void meRejectsMissingOrTamperedTokensWithUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());
    }
}
