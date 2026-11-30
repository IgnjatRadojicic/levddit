package com.levi9.reddit.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.entity.PostImage;
import com.levi9.reddit.post.repository.CommunityPostBarrierRepository;
import com.levi9.reddit.post.repository.PostRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * The shutdown path end to end: community-service's internal call, real Postgres, and the public read endpoints.
 * The test transaction is rolled back, so every test starts with an empty database.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PostCommunityRemovalIntegrationTests {

    private static final long TARGET_COMMUNITY = 100L;
    private static final long OTHER_COMMUNITY = 200L;
    private static final long ADMIN = 42L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private CommunityPostBarrierRepository barriers;

    @Autowired
    private EntityManager entityManager;

    @Test
    void removalHidesOnlyTheShutDownCommunityPostsEverywhere() throws Exception {
        Post first = postRepository.save(new Post("first", "body", 5L, "marko", TARGET_COMMUNITY, "target"));
        Post second = postRepository.save(new Post("second", null, 5L, "marko", TARGET_COMMUNITY, "target"));
        Post other = postRepository.save(new Post("other", "body", 6L, "ana", OTHER_COMMUNITY, "other"));

        Instant earlier = Instant.parse("2026-11-01T10:00:00Z");
        Post alreadyRemoved = postRepository.save(new Post("gone", "body", 7L, "ana", TARGET_COMMUNITY, "target"));
        alreadyRemoved.remove(7L, earlier);

        Post withImage = postRepository.save(new Post("image", "body", 8L, "ana", TARGET_COMMUNITY, "target"));
        PostImage image = withImage.addImage("target/image-key");
        entityManager.flush();

        mockMvc.perform(post("/internal/posts/communities/{communityId}/remove", TARGET_COMMUNITY)
                        .header("X-Actor-Id", ADMIN))
                .andExpect(status().isNoContent());

        assertThat(barriers.findById(TARGET_COMMUNITY).orElseThrow().isClosed()).isTrue();
        assertThat(barriers.findById(TARGET_COMMUNITY).orElseThrow().getClosedBy()).isEqualTo(ADMIN);
        assertThat(reload(first.getId()).getRemovedBy()).isEqualTo(ADMIN);
        assertThat(reload(first.getId()).getRemovedAt()).isNotNull();
        assertThat(reload(second.getId()).getRemovedAt()).isNotNull();
        assertThat(reload(other.getId()).getRemovedAt()).isNull();
        assertThat(reload(alreadyRemoved.getId()).getRemovedBy()).isEqualTo(7L);
        assertThat(reload(alreadyRemoved.getId()).getRemovedAt()).isEqualTo(earlier);

        mockMvc.perform(get("/api/posts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].title").value("other"));
        mockMvc.perform(get("/api/posts/top"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(get("/api/posts/{id}", first.getId()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/posts/{id}/images/{imageId}", withImage.getId(), image.getId()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/posts/{id}/comments", first.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void removingTheSameCommunityTwiceKeepsTheFirstRemoval() throws Exception {
        Post post = postRepository.save(new Post("first", "body", 5L, "marko", TARGET_COMMUNITY, "target"));
        entityManager.flush();

        mockMvc.perform(post("/internal/posts/communities/{communityId}/remove", TARGET_COMMUNITY)
                        .header("X-Actor-Id", ADMIN))
                .andExpect(status().isNoContent());
        Instant firstRemoval = reload(post.getId()).getRemovedAt();

        mockMvc.perform(post("/internal/posts/communities/{communityId}/remove", TARGET_COMMUNITY)
                        .header("X-Actor-Id", 99L))
                .andExpect(status().isNoContent());

        assertThat(reload(post.getId()).getRemovedAt()).isEqualTo(firstRemoval);
        assertThat(reload(post.getId()).getRemovedBy()).isEqualTo(ADMIN);
    }

    private Post reload(long id) {
        entityManager.flush();
        entityManager.clear();
        return postRepository.findById(id).orElseThrow();
    }
}
