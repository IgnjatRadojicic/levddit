package com.levi9.reddit.post.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.levi9.reddit.post.dto.VoteRequest;
import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.exception.InvalidVoteException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.exception.SelfVoteException;
import com.levi9.reddit.post.security.SecurityConfig;
import com.levi9.reddit.post.service.PostCommandService;
import com.levi9.reddit.post.service.PostQueryService;
import com.levi9.reddit.post.service.PostVoteService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The vote endpoints through the real {@link SecurityConfig}: writes need a token, like every other write. */
@WebMvcTest(PostController.class)
@Import(SecurityConfig.class)
class PostVoteControllerTest {

    private static final Actor VOTER = new Actor(42, "ana", false);
    private static final String UPVOTE = "{\"value\":1}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PostQueryService postQueryService;

    @MockitoBean
    private PostCommandService postCommandService;

    @MockitoBean
    private PostVoteService postVoteService;

    private static JwtRequestPostProcessor as(Actor actor) {
        return jwt().jwt(j -> j.subject(String.valueOf(actor.id()))
                .claim("username", actor.username())
                .claim("roles", List.of("USER")));
    }

    @Test
    void withoutToken_isUnauthorized() throws Exception {
        mockMvc.perform(put("/api/posts/3/vote").contentType(MediaType.APPLICATION_JSON).content(UPVOTE))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/posts/3/vote"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(postVoteService);
    }

    @Test
    void upvote_204_andActorFromToken() throws Exception {
        mockMvc.perform(put("/api/posts/3/vote").contentType(MediaType.APPLICATION_JSON).content(UPVOTE)
                        .with(as(VOTER)))
                .andExpect(status().isNoContent());

        verify(postVoteService).vote(3L, (short) 1, VOTER);
    }

    @Test
    void downvote_204() throws Exception {
        mockMvc.perform(put("/api/posts/3/vote").contentType(MediaType.APPLICATION_JSON).content("{\"value\":-1}")
                        .with(as(VOTER)))
                .andExpect(status().isNoContent());

        verify(postVoteService).vote(3L, (short) -1, VOTER);
    }

    @Test
    void withoutValue_isBadRequest() throws Exception {
        mockMvc.perform(put("/api/posts/3/vote").contentType(MediaType.APPLICATION_JSON).content("{}")
                        .with(as(VOTER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("value"));

        verifyNoInteractions(postVoteService);
    }

    @Test
    void invalidValue_isUnprocessable() throws Exception {
        doThrow(new InvalidVoteException((short) 0)).when(postVoteService).vote(3L, (short) 0, VOTER);

        mockMvc.perform(put("/api/posts/3/vote").contentType(MediaType.APPLICATION_JSON).content("{\"value\":0}")
                        .with(as(VOTER)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorType").value("INVALID_VOTE"));
    }

    @Test
    void ownPost_isUnprocessable() throws Exception {
        doThrow(new SelfVoteException(3L)).when(postVoteService).vote(3L, (short) 1, VOTER);

        mockMvc.perform(put("/api/posts/3/vote").contentType(MediaType.APPLICATION_JSON).content(UPVOTE)
                        .with(as(VOTER)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorType").value("SELF_VOTE"));
    }

    @Test
    void missingPost_isNotFound() throws Exception {
        doThrow(new PostNotFoundException(3L)).when(postVoteService).vote(3L, (short) 1, VOTER);

        mockMvc.perform(put("/api/posts/3/vote").contentType(MediaType.APPLICATION_JSON).content(UPVOTE)
                        .with(as(VOTER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorType").value("POST_NOT_FOUND"));
    }

    @Test
    void unvote_204() throws Exception {
        mockMvc.perform(delete("/api/posts/3/vote").with(as(VOTER)))
                .andExpect(status().isNoContent());

        verify(postVoteService).unvote(3L, VOTER);
    }

    @Test
    void unvote_missingPost_isNotFound() throws Exception {
        doThrow(new PostNotFoundException(3L)).when(postVoteService).unvote(3L, VOTER);

        mockMvc.perform(delete("/api/posts/3/vote").with(as(VOTER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorType").value("POST_NOT_FOUND"));
    }

    @Test
    void requestBodyCannotChooseTheVoter() throws Exception {
        mockMvc.perform(put("/api/posts/3/vote").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":1,\"userId\":1,\"username\":\"boss\"}")
                        .with(as(VOTER)))
                .andExpect(status().isNoContent());

        verify(postVoteService).vote(3L, (short) 1, VOTER);
    }
}
