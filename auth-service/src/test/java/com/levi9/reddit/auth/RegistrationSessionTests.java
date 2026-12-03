package com.levi9.reddit.auth;

import com.levi9.reddit.auth.config.NotificationQueueProperties;
import com.levi9.reddit.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The PR #293 review's takeover, over HTTP with real sessions: two browsers sign up with the same address, and the
 * code in the victim's inbox only ever confirms the form the victim's own browser submitted. Each {@link MockHttpSession}
 * is one browser.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class RegistrationSessionTests {
    private static final String VICTIM_EMAIL = "victim@example.test";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SqsClient sqs;

    @Autowired
    private NotificationQueueProperties queueProperties;

    @Autowired
    private JsonMapper json;

    private NotificationQueue queue;
    private final MockHttpSession victim = new MockHttpSession();
    private final MockHttpSession attacker = new MockHttpSession();

    @BeforeEach
    void cleanTables() {
        jdbc.execute("TRUNCATE oauth2_authorization, pending_registrations, users RESTART IDENTITY CASCADE");
        queue = new NotificationQueue(sqs, queueProperties, json);
        queue.clear();
    }

    @Test
    void theAttackerSigningUpFirstCannotHaveTheVictimConfirmTheirForm() throws Exception {
        register(attacker, "mallory", "attacker password 1").andExpect(status().isAccepted());
        String attackerCode = codeFor("mallory");
        register(victim, "alice", "victim password 12").andExpect(status().isAccepted());
        String victimCode = codeFor("alice");

        verify(victim, attackerCode).andExpect(jsonPath("$.verified").value(false));
        verify(victim, victimCode).andExpect(jsonPath("$.verified").value(true));

        assertThat(users.findByUsernameIgnoringCase("alice")).isPresent();
        assertThat(users.findByUsernameIgnoringCase("mallory")).isEmpty();
    }

    @Test
    void theAttackerSigningUpAfterwardsReplacesNothing() throws Exception {
        register(victim, "alice", "victim password 12").andExpect(status().isAccepted());
        String victimCode = codeFor("alice");
        register(attacker, "mallory", "attacker password 1").andExpect(status().isAccepted());

        verify(victim, victimCode).andExpect(jsonPath("$.verified").value(true));
        assertThat(users.findByUsernameIgnoringCase("alice")).isPresent();
        assertThat(users.findByUsernameIgnoringCase("mallory")).isEmpty();
    }

    @Test
    void aCodeOnlyWorksInTheBrowserThatSignedUp() throws Exception {
        register(victim, "alice", "victim password 12").andExpect(status().isAccepted());
        String code = codeFor("alice");

        verify(new MockHttpSession(), code).andExpect(jsonPath("$.verified").value(false));
        verify(attacker, code).andExpect(jsonPath("$.verified").value(false));
        assertThat(users.count()).isZero();

        verify(victim, code).andExpect(jsonPath("$.verified").value(true));
    }

    private ResultActions register(MockHttpSession browser, String username, String password) throws Exception {
        return mvc.perform(post("/api/auth/register").session(browser).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"username":"%s","email":"%s","password":"%s","firstName":"A","lastName":"B"}"""
                        .formatted(username, VICTIM_EMAIL, password)));
    }

    private ResultActions verify(MockHttpSession browser, String code) throws Exception {
        return mvc.perform(post("/api/auth/verify-email").session(browser).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"%s","code":"%s"}""".formatted(VICTIM_EMAIL, code)));
    }

    private String codeFor(String username) {
        long id = jdbc.queryForObject("SELECT id FROM pending_registrations WHERE username = ?", Long.class, username);
        return queue.awaitRegistrationCode(id).get("payload").get("code").asString();
    }
}
