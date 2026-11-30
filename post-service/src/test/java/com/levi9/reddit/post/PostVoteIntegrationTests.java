package com.levi9.reddit.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.entity.PostVoteId;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.repository.PostVoteRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Voting end to end over HTTP against real Postgres: one vote per user, and the cached score follows it. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PostVoteIntegrationTests {

    private static final long AUTHOR = 42L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PostRepository posts;

    @Autowired
    private PostVoteRepository votes;

    @Autowired
    private EntityManager entityManager;

    @Test
    void castSwitchAndRemove_keepTheVoteRowAndScoreInSync() throws Exception {
        long id = newPost();

        cast(id, 6L, 1).andExpect(status().isNoContent());
        reload();
        assertThat(score(id)).isEqualTo(1);
        assertThat(votes.findById(new PostVoteId(id, 6L)).orElseThrow().getValue()).isEqualTo((short) 1);

        cast(id, 6L, -1).andExpect(status().isNoContent()); // switch: -1 - 1 = -2
        reload();
        assertThat(score(id)).isEqualTo(-1);
        assertThat(votes.findById(new PostVoteId(id, 6L)).orElseThrow().getValue()).isEqualTo((short) -1);

        cast(id, 6L, -1).andExpect(status().isNoContent()); // same arrow again: no change
        reload();
        assertThat(score(id)).isEqualTo(-1);

        mockMvc.perform(delete("/api/posts/{id}/vote", id).with(as(6L, "ana")))
                .andExpect(status().isNoContent());
        reload();
        assertThat(score(id)).isZero();
        assertThat(votes.findById(new PostVoteId(id, 6L))).isEmpty();
    }

    @Test
    void twoUsersVotesAreIndependent() throws Exception {
        long id = newPost();

        cast(id, 6L, 1).andExpect(status().isNoContent());
        cast(id, 7L, -1).andExpect(status().isNoContent());
        reload();

        assertThat(score(id)).isZero();
        assertThat(votes.findById(new PostVoteId(id, 6L)).orElseThrow().getValue()).isEqualTo((short) 1);
        assertThat(votes.findById(new PostVoteId(id, 7L)).orElseThrow().getValue()).isEqualTo((short) -1);
    }

    @Test
    void myVoteIsReturnedOnlyToTheCallerWhoVoted() throws Exception {
        long id = newPost();
        cast(id, 6L, 1).andExpect(status().isNoContent());
        reload();

        mockMvc.perform(get("/api/posts/{id}", id).with(as(6L, "ana")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myVote").value(1));
        mockMvc.perform(get("/api/posts/{id}", id).with(as(7L, "marko")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myVote").value(nullValue()));
        mockMvc.perform(get("/api/posts/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myVote").value(nullValue()));
    }

    @Test
    void myVoteIsBatchedOnTheFeedAndTopList() throws Exception {
        long first = newPost();
        long second = newPost();
        cast(first, 6L, 1).andExpect(status().isNoContent());
        reload();

        String feed = mockMvc.perform(get("/api/posts").with(as(6L, "ana")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Object>>read(feed, "$.content")).hasSize(2);
        assertThat(JsonPath.<List<Object>>read(feed, "$.content[?(@.myVote == 1)]")).hasSize(1);

        String top = mockMvc.perform(get("/api/posts/top").with(as(6L, "ana")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Object>>read(top, "$[?(@.myVote == 1)]")).hasSize(1);
    }

    @Test
    void authorAndRemovedPostsCannotBeVotedOn() throws Exception {
        long own = newPost();
        cast(own, AUTHOR, 1).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorType").value("SELF_VOTE"));

        long removed = newPost();
        posts.findById(removed).orElseThrow().remove(AUTHOR, java.time.Instant.now());
        entityManager.flush();
        entityManager.clear();
        cast(removed, 6L, 1).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorType").value("POST_NOT_FOUND"));
        mockMvc.perform(delete("/api/posts/{id}/vote", removed).with(as(6L, "ana")))
                .andExpect(status().isNotFound());
    }

    private long newPost() {
        return posts.save(new Post("Hello", AUTHOR, "marko", 7L, "java")).getId();
    }

    private org.springframework.test.web.servlet.ResultActions cast(long id, long userId, int value) throws Exception {
        return mockMvc.perform(put("/api/posts/{id}/vote", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\":" + value + "}")
                .with(as(userId, "voter" + userId)));
    }

    private void reload() {
        entityManager.flush();
        entityManager.clear();
    }

    private int score(long id) {
        return posts.findById(id).orElseThrow().getScore();
    }

    private static JwtRequestPostProcessor as(long id, String username) {
        return jwt().jwt(j -> j.subject(String.valueOf(id))
                .claim("username", username)
                .claim("roles", List.of("USER")));
    }
}
