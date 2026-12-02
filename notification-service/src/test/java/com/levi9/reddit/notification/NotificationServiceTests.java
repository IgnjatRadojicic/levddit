package com.levi9.reddit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.levi9.reddit.notification.event.CommentCreatedPayload;
import com.levi9.reddit.notification.event.CommentRemovedPayload;
import com.levi9.reddit.notification.event.NotificationMessage;
import com.levi9.reddit.notification.event.PostMilestonePayload;
import com.levi9.reddit.notification.event.PostRemovedPayload;
import com.levi9.reddit.notification.service.NotificationService;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * The rules, against real Postgres: who is notified, what is skipped, and that each event and each milestone
 * counts once. The service is called directly; the queue path is covered by {@code NotificationApplicationTests}.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class NotificationServiceTests {
    private static final Instant OCCURRED = Instant.parse("2026-12-01T13:40:00Z");
    private static final long MARKO = 1L;   // the author
    private static final long ANA = 2L;     // commenter
    private static final long ADMIN = 5L;   // remover

    @Autowired
    private NotificationService service;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper json;

    @BeforeEach
    void cleanTables() {
        jdbc.execute("TRUNCATE notifications, post_milestones, notification_preferences");
    }

    @Test
    void aCommentNotifiesThePostsAuthorWithEverythingTheBellShows() {
        UUID eventId = UUID.randomUUID();

        service.commentCreated(message(eventId, "COMMENT_CREATED"),
                new CommentCreatedPayload(9L, MARKO, "Hello", 13L, ANA, "ana"));

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM notifications WHERE event_id = ?", eventId);
        assertThat(row).containsEntry("recipient_id", MARKO)
                .containsEntry("type", "COMMENT_CREATED")
                .containsEntry("post_id", 9L)
                .containsEntry("comment_id", 13L)
                .containsEntry("post_title", "Hello")
                .containsEntry("actor_username", "ana")
                .containsEntry("milestone", null)
                .containsEntry("read_at", null);
        OffsetDateTime createdAt = jdbc.queryForObject("SELECT created_at FROM notifications WHERE event_id = ?",
                OffsetDateTime.class, eventId);
        assertThat(createdAt.toInstant()).isEqualTo(OCCURRED); // when it happened, not when it was processed
    }

    @Test
    void aCommentOnYourOwnPostNotifiesNobody() {
        service.commentCreated(message(UUID.randomUUID(), "COMMENT_CREATED"),
                new CommentCreatedPayload(9L, MARKO, "Hello", 13L, MARKO, "marko"));

        assertThat(notificationCount()).isZero();
    }

    @Test
    void commentsTurnedOffNotifyNobodyAndTurnedOnAgainDo() {
        setPreference(MARKO, "COMMENT_CREATED", false);
        service.commentCreated(message(UUID.randomUUID(), "COMMENT_CREATED"),
                new CommentCreatedPayload(9L, MARKO, "Hello", 13L, ANA, "ana"));
        assertThat(notificationCount()).isZero();

        setPreference(MARKO, "COMMENT_CREATED", true);
        service.commentCreated(message(UUID.randomUUID(), "COMMENT_CREATED"),
                new CommentCreatedPayload(9L, MARKO, "Hello", 14L, ANA, "ana"));
        assertThat(notificationCount()).isEqualTo(1);
    }

    @Test
    void aPostRemovedByAnAdminNotifiesItsAuthor() {
        service.postRemoved(message(UUID.randomUUID(), "POST_REMOVED"), new PostRemovedPayload(9L, MARKO, "Hello", ADMIN));

        assertThat(recipientsOf("POST_REMOVED")).containsExactly(MARKO);
    }

    @Test
    void aRemovalByTheAuthorThemselvesNotifiesNobody() {
        service.postRemoved(message(UUID.randomUUID(), "POST_REMOVED"), new PostRemovedPayload(9L, MARKO, "Hello", MARKO));
        service.commentRemoved(message(UUID.randomUUID(), "COMMENT_REMOVED"),
                new CommentRemovedPayload(9L, 13L, ANA, "Hello", ANA));

        assertThat(notificationCount()).isZero();
    }

    @Test
    void aRemovedCommentNotifiesTheCommentsAuthorNotThePosts() {
        service.commentRemoved(message(UUID.randomUUID(), "COMMENT_REMOVED"),
                new CommentRemovedPayload(9L, 13L, ANA, "Hello", ADMIN));

        assertThat(recipientsOf("COMMENT_REMOVED")).containsExactly(ANA);
    }

    @Test
    void aMilestoneNotifiesOncePerPostEvenWhenVotesGoBackAndForth() {
        service.postMilestone(message(UUID.randomUUID(), "POST_MILESTONE"), new PostMilestonePayload(9L, MARKO, "Hello", 10));
        // 10 -> 9 -> 10: post-service reports the milestone again, as a new event
        service.postMilestone(message(UUID.randomUUID(), "POST_MILESTONE"), new PostMilestonePayload(9L, MARKO, "Hello", 10));

        assertThat(recipientsOf("POST_MILESTONE")).containsExactly(MARKO);
        assertThat(milestones(9L)).containsExactly(10);
    }

    @Test
    void aMilestoneReachedWhileTurnedOffIsRecordedAndNeverReplayed() {
        setPreference(MARKO, "POST_MILESTONE", false);
        service.postMilestone(message(UUID.randomUUID(), "POST_MILESTONE"), new PostMilestonePayload(9L, MARKO, "Hello", 10));

        assertThat(notificationCount()).isZero();
        assertThat(milestones(9L)).containsExactly(10);

        setPreference(MARKO, "POST_MILESTONE", true);
        service.postMilestone(message(UUID.randomUUID(), "POST_MILESTONE"), new PostMilestonePayload(9L, MARKO, "Hello", 10));
        assertThat(notificationCount()).isZero();
    }

    @Test
    void theSameEventHandledTwiceGivesOneNotification() {
        var message = message(UUID.randomUUID(), "COMMENT_CREATED");
        var payload = new CommentCreatedPayload(9L, MARKO, "Hello", 13L, ANA, "ana");

        service.commentCreated(message, payload);
        service.commentCreated(message, payload);

        assertThat(notificationCount()).isEqualTo(1);
    }

    @Test
    void removalsCannotBeTurnedOff() {
        assertThatThrownBy(() -> setPreference(MARKO, "POST_REMOVED", false))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private NotificationMessage message(UUID eventId, String type) {
        return new NotificationMessage(eventId, type, OCCURRED, json.createObjectNode());
    }

    private void setPreference(long userId, String type, boolean enabled) {
        jdbc.update("""
                INSERT INTO notification_preferences (user_id, type, enabled) VALUES (?, ?, ?)
                ON CONFLICT (user_id, type) DO UPDATE SET enabled = EXCLUDED.enabled""", userId, type, enabled);
    }

    private int notificationCount() {
        return jdbc.queryForObject("SELECT count(*) FROM notifications", Integer.class);
    }

    private List<Long> recipientsOf(String type) {
        return jdbc.queryForList("SELECT recipient_id FROM notifications WHERE type = ?", Long.class, type);
    }

    private List<Integer> milestones(long postId) {
        return jdbc.queryForList("SELECT milestone FROM post_milestones WHERE post_id = ?", Integer.class, postId);
    }
}
