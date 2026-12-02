package com.levi9.reddit.post.controller;

import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.security.SecurityConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SitemapController.class)
@Import(SecurityConfig.class)
class SitemapControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean PostRepository repository;
    @MockitoBean JwtDecoder decoder;

    @Test
    void anonymousRequestsGetOnlyIdentifiersAndPageCount() throws Exception {
        var request = PageRequest.of(1, 2);
        when(repository.findSitemapIds(request)).thenReturn(new PageImpl<>(List.of(11L), request, 3));
        mvc.perform(get("/api/posts/sitemap/entries").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries[0]").value("11"))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void anonymousCountReturnsOnlyTheScalarCountIncludingZero() throws Exception {
        when(repository.countSitemapEligible()).thenReturn(0L, 3L);
        mvc.perform(get("/api/posts/sitemap/count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0));
        mvc.perform(get("/api/posts/sitemap/count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(3));
    }

    @Test
    void invalidPaginationIsRejectedBeforeQuerying() throws Exception {
        mvc.perform(get("/api/posts/sitemap/entries").param("page", "-1"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/posts/sitemap/entries").param("size", "1001"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/posts/sitemap/entries").param("size", "0"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(repository);
    }
}

