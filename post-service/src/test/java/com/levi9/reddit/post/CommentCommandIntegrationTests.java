package com.levi9.reddit.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.repository.CommentRepository;
import com.levi9.reddit.post.repository.PostRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CommentCommandIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired PostRepository posts;
    @Autowired CommentRepository comments;
    @Autowired EntityManager entityManager;

    @Test
    void createListAndRemoveKeepsCountAndAuditFields() throws Exception {
        Post post = posts.save(new Post("Title", 7L, "postauthor", 100L, "java"));
        String response = mvc.perform(post("/api/posts/{id}/comments", post.getId())
                        .with(as(42, "marko"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Hello\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorId").value(42))
                .andExpect(jsonPath("$.content").value("Hello"))
                .andReturn().getResponse().getContentAsString();
        Number commentId = JsonPath.read(response, "$.id");
        entityManager.flush();
        entityManager.clear();
        assertThat(posts.findById(post.getId()).orElseThrow().getCommentCount()).isEqualTo(1);
        mvc.perform(get("/api/posts/{id}/comments", post.getId()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(delete("/api/comments/{id}", commentId).with(as(43, "ana")))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/comments/{id}", commentId).with(as(42, "marko")))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/comments/{id}", commentId).with(as(42, "marko")))
                .andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();
        assertThat(posts.findById(post.getId()).orElseThrow().getCommentCount()).isZero();
        assertThat(comments.findById(commentId.longValue()).orElseThrow().getRemovedBy()).isEqualTo(42L);
        mvc.perform(get("/api/posts/{id}/comments", post.getId()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void invalidAndUnauthorizedRequestsDoNotWrite() throws Exception {
        Post post = posts.save(new Post("Title", 7L, "writer", 100L, "java"));
        String url = "/api/posts/" + post.getId() + "/comments";
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Hi\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(url).with(as(42, "marko")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(url).with(as(TestcontainersConfiguration.NON_MEMBER, "nonmember"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Hi\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/comments/999999").with(as(42, "marko")))
                .andExpect(status().isNotFound());
        assertThat(posts.findById(post.getId()).orElseThrow().getCommentCount()).isZero();
    }

    @Test
    void removedPostRejectsCreationButAdminCanRemoveItsExistingComment() throws Exception {
        Post post = posts.save(new Post("Title", 7L, "writer", 100L, "java"));
        String response = mvc.perform(post("/api/posts/{id}/comments", post.getId()).with(as(42, "marko"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Hi\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Number commentId = JsonPath.read(response, "$.id");
        post.remove(7L, java.time.Instant.now());
        entityManager.flush();
        mvc.perform(post("/api/posts/{id}/comments", post.getId()).with(as(42, "marko"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Hi again\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/comments/{id}", commentId).with(jwt().jwt(token -> token.subject("1")
                        .claim("username", "admin").claim("roles", java.util.List.of("ADMIN")))))
                .andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();
        assertThat(posts.findById(post.getId()).orElseThrow().getCommentCount()).isZero();
        assertThat(comments.findById(commentId.longValue()).orElseThrow().getRemovedBy()).isEqualTo(1L);
    }

    @Test
    void inactiveCommunityCannotReceiveComments() throws Exception {
        Post post = posts.save(new Post("Title", 7L, "writer", TestcontainersConfiguration.UNAVAILABLE_COMMUNITY, "old"));
        mvc.perform(post("/api/posts/{id}/comments", post.getId()).with(as(42, "marko"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Hi\"}"))
                .andExpect(status().isUnprocessableContent());
        assertThat(post.getCommentCount()).isZero();
    }

    private static JwtRequestPostProcessor as(long id, String username) {
        return jwt().jwt(token -> token.subject(Long.toString(id)).claim("username", username));
    }
}
