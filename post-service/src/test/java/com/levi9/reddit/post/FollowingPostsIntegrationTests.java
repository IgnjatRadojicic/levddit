package com.levi9.reddit.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.repository.PostRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** GET /api/posts/following against real Postgres: only joined communities, both orderings, real paging. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FollowingPostsIntegrationTests {

    private static final long USER = 42L;
    private static final long JOINED = 7L;
    private static final long ALSO_JOINED = 9L;
    private static final long NOT_JOINED = 11L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PostRepository posts;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void clearJoinedCommunities() {
        TestcontainersConfiguration.clearJoinedCommunities();
    }

    @Test
    void new_ordersByCreatedAtAndPaginatesOnlyJoinedCommunities() throws Exception {
        TestcontainersConfiguration.setJoinedCommunities(USER, List.of(JOINED, ALSO_JOINED));
        Post oldest = savePost("Oldest", JOINED);
        Post middle = savePost("Middle", ALSO_JOINED);
        Post newest = savePost("Newest", JOINED);
        savePost("Not joined", NOT_JOINED);
        createdAt(oldest, Instant.parse("2026-11-01T10:00:00Z"));
        createdAt(middle, Instant.parse("2026-11-02T10:00:00Z"));
        createdAt(newest, Instant.parse("2026-11-03T10:00:00Z"));

        mockMvc.perform(get("/api/posts/following").with(asUser()).param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", contains("Newest", "Middle")))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(get("/api/posts/following").with(asUser()).param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", contains("Oldest")));
    }

    @Test
    void top_ordersByScoreAndSkipsRemovedPosts() throws Exception {
        TestcontainersConfiguration.setJoinedCommunities(USER, List.of(JOINED, ALSO_JOINED));
        savePostWithScore("Low", JOINED, 1);
        savePostWithScore("High", ALSO_JOINED, 10);
        savePostWithScore("Not joined but huge", NOT_JOINED, 100);
        Post removed = savePostWithScore("Removed but huge", JOINED, 100);
        posts.findById(removed.getId()).orElseThrow().remove(USER, Instant.now());

        mockMvc.perform(get("/api/posts/following").with(asUser()).param("sort", "top"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", contains("High", "Low")))
                .andExpect(jsonPath("$.content", hasSize(2)));
    }

    @Test
    void withoutJoinedCommunities_returnsAnEmptyPage() throws Exception {
        TestcontainersConfiguration.setJoinedCommunities(USER, List.of());
        savePost("Whatever", JOINED);

        mockMvc.perform(get("/api/posts/following").with(asUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    /**
     * Like production, no test transaction wraps the request, so a transaction held during the community-service
     * call would show; the post is committed for real and the lazy images are read after the call.
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void asksCommunityServiceOutsideAnyTransaction() throws Exception {
        long community = 7_007L;
        TestcontainersConfiguration.setJoinedCommunities(USER, List.of(community));
        Post post = savePost("Committed", community);
        try {
            mockMvc.perform(get("/api/posts/following").with(asUser()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].title", contains("Committed")))
                    .andExpect(jsonPath("$.content[0].images", hasSize(0)));

            assertThat(TestcontainersConfiguration.transactionActiveDuringJoinedLookup()).isFalse();
        } finally {
            posts.deleteById(post.getId());
        }
    }

    private Post savePost(String title, long communityId) {
        return savePostWithScore(title, communityId, 0);
    }

    private Post savePostWithScore(String title, long communityId, int score) {
        Post post = new Post(title, 1L, "luka", communityId, "community" + communityId);
        post.updateScore(score);
        return posts.saveAndFlush(post);
    }

    private void createdAt(Post post, Instant at) {
        jdbc.update("update post.posts set created_at = ? where id = ?", Timestamp.from(at), post.getId());
    }

    private static JwtRequestPostProcessor asUser() {
        return jwt().jwt(j -> j.subject(String.valueOf(USER))
                .claim("username", "demo")
                .claim("roles", List.of("USER")));
    }
}
