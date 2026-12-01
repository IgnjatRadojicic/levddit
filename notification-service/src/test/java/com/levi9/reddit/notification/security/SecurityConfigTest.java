package com.levi9.reddit.notification.security;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(SecurityConfigTest.Probe.class)
@Import({SecurityConfig.class, SecurityConfigTest.Probe.class})
class SecurityConfigTest {
    @Autowired MockMvc mvc;

    @Test
    void notificationApiRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/notifications/probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
        mvc.perform(get("/api/notifications/probe").with(jwt()))
                .andExpect(status().isOk());
    }

    @RestController
    static class Probe {
        @GetMapping("/api/notifications/probe")
        String probe() { return "ok"; }
    }
}
