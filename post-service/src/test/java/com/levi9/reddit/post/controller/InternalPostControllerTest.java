package com.levi9.reddit.post.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.levi9.reddit.post.security.SecurityConfig;
import com.levi9.reddit.post.service.PostRemovalService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The internal removal endpoint: reachable without a token, because it is only exposed on the private network. */
@WebMvcTest(InternalPostController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "app.mock-auth.enabled=false")
class InternalPostControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PostRemovalService postRemovalService;

    @Test
    void removePostsOfCommunity_withActorHeader_returnsNoContent() throws Exception {
        mockMvc.perform(post("/internal/posts/communities/{communityId}/remove", 7)
                        .header("X-Actor-Id", 42))
                .andExpect(status().isNoContent());

        verify(postRemovalService).removeAllInCommunity(7L, 42L);
    }

    @Test
    void removePostsOfCommunity_withoutActorHeader_isBadRequest() throws Exception {
        mockMvc.perform(post("/internal/posts/communities/{communityId}/remove", 7))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(postRemovalService);
    }
}
