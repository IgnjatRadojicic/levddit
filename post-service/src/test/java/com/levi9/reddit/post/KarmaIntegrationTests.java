package com.levi9.reddit.post;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.levi9.reddit.post.entity.Comment;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.repository.CommentRepository;
import com.levi9.reddit.post.repository.PostRepository;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** GET /api/karma/{username} against real Postgres: summed scores of visible posts and comments. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional // every test's data is rolled back afterwards
class KarmaIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private CommentRepository commentRepository;

    @Test
    void getKarma_sumsPostAndCommentScores() throws Exception {
        Post first = savePost("ana", 10);
        savePost("ana", -3);
        saveComment(first, "ana", 4);
        saveComment(first, "ana", 1);

        mockMvc.perform(get("/api/karma/ana"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("ana"))
                .andExpect(jsonPath("$.postKarma").value(7))
                .andExpect(jsonPath("$.commentKarma").value(5))
                .andExpect(jsonPath("$.karma").value(12));
    }

    @Test
    void getKarma_whenPostOrCommentRemoved_itStopsCounting() throws Exception {
        Post visible = savePost("ana", 10);
        Post removed = savePost("ana", 100);
        removed.remove(99L, Instant.now());
        postRepository.saveAndFlush(removed);
        saveComment(visible, "ana", 2);
        Comment removedComment = saveComment(visible, "ana", 50);
        removedComment.remove(99L, Instant.now());
        commentRepository.saveAndFlush(removedComment);

        mockMvc.perform(get("/api/karma/ana"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postKarma").value(10))
                .andExpect(jsonPath("$.commentKarma").value(2))
                .andExpect(jsonPath("$.karma").value(12));
    }

    @Test
    void getKarma_ignoresOtherUsersScores() throws Exception {
        Post anas = savePost("ana", 3);
        savePost("luka", 40);
        saveComment(anas, "luka", 20);

        mockMvc.perform(get("/api/karma/ana"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.karma").value(3));
    }

    @Test
    void getKarma_matchesUsernameIgnoringCase() throws Exception {
        Post post = savePost("Ana", 6);
        saveComment(post, "ana", 1);

        mockMvc.perform(get("/api/karma/ANA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("ANA"))
                .andExpect(jsonPath("$.karma").value(7));
    }

    @Test
    void getKarma_whenUserUnknown_returnsZeroNotNotFound() throws Exception {
        mockMvc.perform(get("/api/karma/nobody"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postKarma").value(0))
                .andExpect(jsonPath("$.commentKarma").value(0))
                .andExpect(jsonPath("$.karma").value(0));
    }

    @Test
    void getKarma_canBeNegative() throws Exception {
        Post post = savePost("ana", -8);
        saveComment(post, "ana", -2);

        mockMvc.perform(get("/api/karma/ana"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.karma").value(-10));
    }

    private Post savePost(String author, int score) {
        Post post = new Post("Post by " + author, 1L, author, 7L, "java");
        post.updateScore(score);
        return postRepository.saveAndFlush(post);
    }

    private Comment saveComment(Post post, String author, int score) {
        Comment comment = new Comment(post.getId(), 1L, author, "Comment by " + author);
        comment.updateScore(score);
        return commentRepository.saveAndFlush(comment);
    }
}
