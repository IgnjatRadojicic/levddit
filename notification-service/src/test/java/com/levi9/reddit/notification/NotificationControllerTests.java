package com.levi9.reddit.notification;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class NotificationControllerTests {
    private static final long USER = 70201L;
    private static final long OTHER_USER = 70202L;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    void listIsCallerScopedPagedAndNewestFirst() throws Exception {
        clean(USER, OTHER_USER);
        insert(USER, "COMMENT_CREATED", "Old title", "ana", "2026-12-01T10:00:00Z", null);
        insert(USER, "POST_MILESTONE", "New title", null, "2026-12-01T11:00:00Z", null);
        insert(USER, "POST_REMOVED", "Read title", null, "2026-12-01T09:00:00Z", "2026-12-01T09:30:00Z");
        insert(OTHER_USER, "POST_REMOVED", "Private title", null, "2026-12-01T13:00:00Z", null);

        mvc.perform(get("/api/notifications").param("page", "0").param("size", "2")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].title").value("Your post reached 10 upvotes"))
                .andExpect(jsonPath("$.content[0].postId").value(9))
                .andExpect(jsonPath("$.content[0].read").value(false))
                .andExpect(jsonPath("$.content[1].description").value("ana commented on “Old title”."))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));

        mvc.perform(get("/api/notifications").param("page", "0").param("size", "1")
                        .param("unreadOnly", "true")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Your post reached 10 upvotes"));
    }

    @Test
    void milestoneOfOneUpvoteIsSingular() throws Exception {
        clean(USER);
        jdbc.update("""
                INSERT INTO notifications (event_id, recipient_id, type, post_id, post_title, milestone, created_at)
                VALUES (?, ?, 'POST_MILESTONE', 9, 'First', 1, now())
                """, UUID.randomUUID(), USER);

        mvc.perform(get("/api/notifications").with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Your post reached 1 upvote"));
    }

    @Test
    void unreadCountAndMarkReadRespectOwnershipAndAreIdempotent() throws Exception {
        clean(USER, OTHER_USER);
        long own = insert(USER, "COMMENT_CREATED", "Own", "ana", "2026-12-01T10:00:00Z", null);
        long others = insert(OTHER_USER, "POST_REMOVED", "Others", null, "2026-12-01T10:00:00Z", null);

        mvc.perform(get("/api/notifications/unread-count")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));
        mvc.perform(patch("/api/notifications/{id}/read", others)
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Notification not found"))
                .andExpect(jsonPath("$.errorType").value("NOTIFICATION_NOT_FOUND"));
        mvc.perform(patch("/api/notifications/{id}/read", own)
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isNoContent());
        mvc.perform(patch("/api/notifications/{id}/read", own)
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/notifications/unread-count")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void markAllReadOnlyChangesTheCallerRows() throws Exception {
        clean(USER, OTHER_USER);
        long own = insert(USER, "POST_REMOVED", "Own", null, "2026-12-01T10:00:00Z", null);
        long others = insert(OTHER_USER, "POST_REMOVED", "Others", null, "2026-12-01T10:00:00Z", null);

        mvc.perform(post("/api/notifications/read-all")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/notifications/read-all")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isNoContent());

        org.assertj.core.api.Assertions.assertThat(readAt(own)).isNotNull();
        org.assertj.core.api.Assertions.assertThat(readAt(others)).isNull();
    }

    @Test
    void preferencesDefaultOnAndPersistBothValues() throws Exception {
        clean(USER);
        mvc.perform(get("/api/notifications/preferences")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comments").value(true))
                .andExpect(jsonPath("$.milestones").value(true));

        mvc.perform(put("/api/notifications/preferences")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER))))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comments":false,"milestones":true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comments").value(false))
                .andExpect(jsonPath("$.milestones").value(true));
        mvc.perform(get("/api/notifications/preferences")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comments").value(false))
                .andExpect(jsonPath("$.milestones").value(true));

        mvc.perform(put("/api/notifications/preferences")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER))))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comments":true}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Request validation failed"))
                .andExpect(jsonPath("$.errors[0].field").value("milestones"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
    }

    @Test
    void listRequiresAuthenticationAndValidPagination() throws Exception {
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/notifications").param("page", "-1")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Request validation failed"))
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
        mvc.perform(get("/api/notifications").param("size", "101")
                        .with(jwt().jwt(token -> token.subject(Long.toString(USER)))))
                .andExpect(status().isBadRequest());
    }

    private long insert(long recipient, String type, String title, String actor, String createdAt, String readAt) {
        return jdbc.queryForObject("""
                        INSERT INTO notifications
                            (event_id, recipient_id, type, post_id, post_title, actor_username, milestone, created_at, read_at)
                        VALUES (?, ?, ?, 9, ?, ?, 10, ?, ?)
                        RETURNING id
                        """, Long.class, UUID.randomUUID(), recipient, type, title, actor,
                OffsetDateTime.parse(createdAt.replace("Z", "+00:00")),
                readAt == null ? null : OffsetDateTime.parse(readAt.replace("Z", "+00:00")));
    }

    private OffsetDateTime readAt(long id) {
        return jdbc.queryForObject("SELECT read_at FROM notifications WHERE id = ?", OffsetDateTime.class, id);
    }

    private void clean(long... users) {
        for (long user : users) {
            jdbc.update("DELETE FROM notifications WHERE recipient_id = ?", user);
            jdbc.update("DELETE FROM notification_preferences WHERE user_id = ?", user);
        }
    }
}
