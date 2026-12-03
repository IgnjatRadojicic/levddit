package com.levi9.reddit.auth;

import com.levi9.reddit.auth.config.NotificationQueueProperties;
import com.levi9.reddit.auth.entity.User;
import com.levi9.reddit.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The ban endpoints through the real resource server: tokens signed with auth-service's own key, as the gateway
 * relays them, and real Postgres. A ban ends the user's logins (their authorizations are deleted); only an admin
 * token may do it, and an unban brings no session back. A ban is reported on the notification queue (Moto) for the
 * ban email.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AdminBanTests {
    private static final String ADMIN_PREFIX = adminPrefix();
    private static String adminPrefix() {
        try (var stream = AdminBanTests.class.getResourceAsStream("/admin-api.properties")) {
            var properties = new java.util.Properties();
            properties.load(stream);
            return properties.getProperty("app.admin-api-prefix");
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    private static final String ISSUER = "http://localhost:3000";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtEncoder ourKey;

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

    private User admin;
    private User marko;
    private User other;

    @BeforeEach
    void usersWithLogins() {
        jdbc.execute("TRUNCATE oauth2_authorization, users RESTART IDENTITY CASCADE");
        admin = users.save(new User("admin", "admin@example.test", "hash", "Admin", "User"));
        marko = users.save(new User("marko", "marko@example.test", "hash", "Marko", "Markovic"));
        other = users.save(new User("other", "other@example.test", "hash", "Other", "User"));
        insertAuthorization("marko-laptop", marko.getId());
        insertAuthorization("marko-phone", marko.getId());
        insertAuthorization("other-laptop", other.getId());
        queue = new NotificationQueue(sqs, queueProperties, json);
        queue.clear();
    }

    @Test
    void aBanIsReportedForTheBanEmail() throws Exception {
        ban("marko", token(admin, "ADMIN")).andExpect(status().isNoContent());

        JsonNode payload = queue.awaitEvent("USER_BANNED", "marko").get("payload");
        assertThat(payload.get("userId").asLong()).isEqualTo(marko.getId());
        assertThat(payload.get("reason").asString()).isEqualTo("spam");
    }

    @Test
    void aRejectedSecondBanIsNotReported() throws Exception {
        String adminToken = token(admin, "ADMIN");
        ban("marko", adminToken).andExpect(status().isNoContent());
        queue.awaitEvent("USER_BANNED", "marko");

        ban("marko", adminToken).andExpect(status().isConflict());

        queue.assertNoEvent("USER_BANNED", "marko", Duration.ofSeconds(2));
    }

    @Test
    void anAdminsBanEndsEveryLoginOfThatUserAndNoOneElses() throws Exception {
        ban("marko", token(admin, "ADMIN")).andExpect(status().isNoContent());

        User banned = users.findById(marko.getId()).orElseThrow();
        assertThat(banned.isBanned()).isTrue();
        assertThat(banned.getBannedBy()).isEqualTo(admin.getId());
        assertThat(authorizationIds()).containsExactly("other-laptop");
    }

    @Test
    void aUsersTokenCannotBan() throws Exception {
        ban("marko", token(other, "USER")).andExpect(status().isForbidden());

        assertThat(users.findById(marko.getId()).orElseThrow().isBanned()).isFalse();
        assertThat(authorizationIds()).containsExactlyInAnyOrder("marko-laptop", "marko-phone", "other-laptop");
    }

    @Test
    void withoutATokenNothingHappens() throws Exception {
        mvc.perform(post(ADMIN_PREFIX + "/users/marko/ban").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"spam\"}"))
                .andExpect(status().isUnauthorized());

        assertThat(users.findById(marko.getId()).orElseThrow().isBanned()).isFalse();
    }

    @Test
    void anUnbanBringsNoSessionBack() throws Exception {
        String adminToken = token(admin, "ADMIN");
        ban("marko", adminToken).andExpect(status().isNoContent());

        mvc.perform(delete(ADMIN_PREFIX + "/users/marko/ban").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        assertThat(users.findById(marko.getId()).orElseThrow().isBanned()).isFalse();
        assertThat(authorizationIds()).containsExactly("other-laptop");
    }

    @Test
    void theOldPathNoLongerBans() throws Exception {
        mvc.perform(post("/api/users/marko/ban")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(admin, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"spam\"}"))
                .andExpect(status().isNotFound());

        assertThat(users.findById(marko.getId()).orElseThrow().isBanned()).isFalse();
    }

    /** The prefix alone is the rule: even a path with no endpoint behind it is refused to a user, not just "not found". */
    @Test
    void everythingUnderTheAdminPrefixIsAdminOnlyByItsPath() throws Exception {
        mvc.perform(get(ADMIN_PREFIX + "/users/marko/anything").header(HttpHeaders.AUTHORIZATION, "Bearer " + token(other, "USER")))
                .andExpect(status().isForbidden());
        mvc.perform(get(ADMIN_PREFIX + "/users/marko/anything").header(HttpHeaders.AUTHORIZATION, "Bearer " + token(admin, "ADMIN")))
                .andExpect(status().isNotFound());
        mvc.perform(get(ADMIN_PREFIX + "/users/marko/anything")).andExpect(status().isUnauthorized());
    }

    private ResultActions ban(String username, String bearer) throws Exception {
        return mvc.perform(post(ADMIN_PREFIX + "/users/{username}/ban", username)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"spam\"}"));
    }

    /** An access token as auth-service issues one: sub = user id, username, roles. */
    private String token(User user, String role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(user.getId()))
                .claim("username", user.getUsername())
                .claim("roles", new ArrayList<>(List.of(role)))
                .issuedAt(now)
                .expiresAt(now.plus(Duration.ofMinutes(15)))
                .build();
        return ourKey.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims))
                .getTokenValue();
    }

    /** The minimum Spring's schema requires. The principal name is the user id, as the login stores it. */
    private void insertAuthorization(String id, long userId) {
        jdbc.update("""
                INSERT INTO oauth2_authorization (id, registered_client_id, principal_name, authorization_grant_type)
                VALUES (?, 'client', ?, 'authorization_code')""", id, String.valueOf(userId));
    }

    private List<String> authorizationIds() {
        return jdbc.queryForList("SELECT id FROM oauth2_authorization ORDER BY id", String.class);
    }
}
