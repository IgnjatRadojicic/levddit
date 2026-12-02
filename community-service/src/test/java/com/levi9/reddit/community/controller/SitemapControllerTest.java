package com.levi9.reddit.community.controller;

import com.levi9.reddit.community.repository.CommunityRepository;
import com.levi9.reddit.community.config.SecurityConfig;
import com.levi9.reddit.community.dto.CommunityDetailDTO;
import com.levi9.reddit.community.service.CommunityService;
import com.levi9.reddit.community.service.CommunityMembershipService;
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

@WebMvcTest({SitemapController.class, CommunityController.class})
@Import(SecurityConfig.class)
class SitemapControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean CommunityRepository repository;
    @MockitoBean CommunityService communityService;
    @MockitoBean CommunityMembershipService membershipService;
    @MockitoBean JwtDecoder decoder;

    @Test
    void sitemapRemainsAValidCommunityName() throws Exception {
        when(communityService.getCommunity("sitemap", null))
                .thenReturn(new CommunityDetailDTO(1L, "sitemap", null, 1L, 0, null, false));
        mvc.perform(get("/api/communities/sitemap"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("sitemap"));
    }

    @Test
    void anonymousRequestsGetOnlyIdentifiersAndPageCount() throws Exception {
        var request = PageRequest.of(1, 2);
        when(repository.findSitemapNames(request)).thenReturn(new PageImpl<>(List.of("java"), request, 3));
        mvc.perform(get("/api/communities/sitemap/entries").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries[0]").value("java"))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void anonymousCountReturnsOnlyTheScalarCountIncludingZero() throws Exception {
        when(repository.countSitemapEligible()).thenReturn(0L, 3L);
        mvc.perform(get("/api/communities/sitemap/count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0));
        mvc.perform(get("/api/communities/sitemap/count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(3));
    }

    @Test
    void invalidPaginationIsRejectedBeforeQuerying() throws Exception {
        mvc.perform(get("/api/communities/sitemap/entries").param("page", "-1"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/communities/sitemap/entries").param("size", "1001"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/communities/sitemap/entries").param("size", "0"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(repository);
    }
}

