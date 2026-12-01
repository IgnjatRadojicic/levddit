package com.levi9.reddit.post.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.levi9.reddit.post.dto.KarmaDTO;
import com.levi9.reddit.post.security.SecurityConfig;
import com.levi9.reddit.post.service.KarmaQueryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(KarmaController.class)
@Import(SecurityConfig.class)
class KarmaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private KarmaQueryService karmaQueryService;

    @Test
    void getKarma_isPublicAndReturnsTheSplit() throws Exception {
        when(karmaQueryService.getKarma("ana")).thenReturn(new KarmaDTO("ana", 7, 5, 12));

        mockMvc.perform(get("/api/karma/ana"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("ana"))
                .andExpect(jsonPath("$.postKarma").value(7))
                .andExpect(jsonPath("$.commentKarma").value(5))
                .andExpect(jsonPath("$.karma").value(12));
    }

    @Test
    void getKarma_withUsernameOver30Characters_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/karma/" + "a".repeat(31)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(karmaQueryService);
    }

    @Test
    void postToKarma_withoutCaller_isUnauthorized() throws Exception {
        mockMvc.perform(post("/api/karma/ana"))
                .andExpect(status().isUnauthorized());
    }
}
