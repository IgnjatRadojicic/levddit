package com.levi9.reddit.auth;

import com.levi9.reddit.auth.entity.User;
import com.levi9.reddit.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * notification-service's address lookup: no token (the private network is the boundary), only id, username and email,
 * banned users included (the ban email goes to them), deleted users not. Only reads are open.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class InternalUserApiTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    private User marko;

    @BeforeEach
    void oneUser() {
        jdbc.execute("TRUNCATE oauth2_authorization, pending_registrations, users RESTART IDENTITY CASCADE");
        marko = users.save(new User("marko", "marko@example.test", "hash", "Marko", "Markovic"));
    }

    @Test
    void returnsOnlyWhatAnEmailNeedsWithoutAToken() throws Exception {
        mvc.perform(get("/internal/users/{id}", marko.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(marko.getId()))
                .andExpect(jsonPath("$.username").value("marko"))
                .andExpect(jsonPath("$.email").value("marko@example.test"))
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void aBannedUserIsStillFound() throws Exception {
        marko.ban(1L, "spam", Instant.now());
        users.save(marko);

        mvc.perform(get("/internal/users/{id}", marko.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("marko@example.test"));
    }

    @Test
    void aDeletedUserIsNotFound() throws Exception {
        marko.delete();
        users.save(marko);

        mvc.perform(get("/internal/users/{id}", marko.getId())).andExpect(status().isNotFound());
    }

    @Test
    void anUnknownUserIsNotFound() throws Exception {
        mvc.perform(get("/internal/users/{id}", 999_999)).andExpect(status().isNotFound());
    }

    @Test
    void onlyReadsAreOpen() throws Exception {
        mvc.perform(post("/internal/users/{id}", marko.getId())).andExpect(status().isUnauthorized());
    }

    // --- The same lookup for a sign-up that has no account yet ---

    @Test
    void aPendingSignUpIsFoundByItsIdWithOnlyWhatTheCodeEmailNeeds() throws Exception {
        Long id = jdbc.queryForObject("""
                INSERT INTO pending_registrations (username, email, password_hash, first_name, last_name, expires_at)
                VALUES ('ana', 'ana@example.test', 'hash', 'Ana', 'Anic', now() + interval '1 day') RETURNING id
                """, Long.class);

        mvc.perform(get("/internal/pending-registrations/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.username").value("ana"))
                .andExpect(jsonPath("$.email").value("ana@example.test"))
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void anUnknownOrExpiredSignUpIsNotFound() throws Exception {
        Long expired = jdbc.queryForObject("""
                INSERT INTO pending_registrations (username, email, password_hash, first_name, last_name, expires_at)
                VALUES ('old', 'old@example.test', 'hash', 'Old', 'One', now() - interval '1 minute') RETURNING id
                """, Long.class);

        mvc.perform(get("/internal/pending-registrations/{id}", expired)).andExpect(status().isNotFound());
        mvc.perform(get("/internal/pending-registrations/{id}", 999_999)).andExpect(status().isNotFound());
    }
}
