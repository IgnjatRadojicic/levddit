package com.levi9.reddit.post.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.exception.CommentNotFoundException;
import com.levi9.reddit.post.exception.InvalidVoteException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.exception.SelfVoteException;
import com.levi9.reddit.post.security.SecurityConfig;
import com.levi9.reddit.post.service.CommentCommandService;
import com.levi9.reddit.post.service.CommentVoteService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Comment vote writes use the real security rules and derive the voter from the JWT. */
@WebMvcTest(CommentController.class)
@Import(SecurityConfig.class)
class CommentVoteControllerTest {

    private static final Actor VOTER = new Actor(42L, "ana", false);
    private static final String UPVOTE = "{\"value\":1}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CommentCommandService comments;

    @MockitoBean
    private CommentVoteService votes;

    private static JwtRequestPostProcessor as(Actor actor) {
        return jwt().jwt(j -> j.subject(String.valueOf(actor.id()))
                .claim("username", actor.username())
                .claim("roles", List.of("USER")));
    }

    @Test
    void withoutToken_isUnauthorized() throws Exception {
        mockMvc.perform(put("/api/comments/3/vote").contentType(MediaType.APPLICATION_JSON).content(UPVOTE))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/comments/3/vote"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(votes);
    }

    @Test
    void upvote_204_andActorComesFromToken() throws Exception {
        mockMvc.perform(put("/api/comments/3/vote").contentType(MediaType.APPLICATION_JSON).content(UPVOTE)
                        .with(as(VOTER)))
                .andExpect(status().isNoContent());

        verify(votes).vote(3L, (short) 1, VOTER);
    }

    @Test
    void downvote_204() throws Exception {
        mockMvc.perform(put("/api/comments/3/vote").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":-1}").with(as(VOTER)))
                .andExpect(status().isNoContent());

        verify(votes).vote(3L, (short) -1, VOTER);
    }

    @Test
    void missingOrNullValue_isBadRequest() throws Exception {
        mockMvc.perform(put("/api/comments/3/vote").contentType(MediaType.APPLICATION_JSON).content("{}")
                        .with(as(VOTER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("value"));
        mockMvc.perform(put("/api/comments/3/vote").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":null}").with(as(VOTER)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(votes);
    }

    @Test
    void malformedBody_isBadRequest() throws Exception {
        mockMvc.perform(put("/api/comments/3/vote").contentType(MediaType.APPLICATION_JSON)
                        .content("not-json").with(as(VOTER)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(votes);
    }

    @Test
    void invalidValue_isUnprocessable() throws Exception {
        doThrow(new InvalidVoteException((short) 0)).when(votes).vote(3L, (short) 0, VOTER);

        mockMvc.perform(put("/api/comments/3/vote").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":0}").with(as(VOTER)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorType").value("INVALID_VOTE"));
    }

    @Test
    void ownComment_isUnprocessable() throws Exception {
        doThrow(new SelfVoteException("comment", 3L)).when(votes).vote(3L, (short) 1, VOTER);

        mockMvc.perform(put("/api/comments/3/vote").contentType(MediaType.APPLICATION_JSON).content(UPVOTE)
                        .with(as(VOTER)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorType").value("SELF_VOTE"));
    }

    @Test
    void missingComment_isNotFound() throws Exception {
        doThrow(new CommentNotFoundException(3L)).when(votes).vote(3L, (short) 1, VOTER);

        mockMvc.perform(put("/api/comments/3/vote").contentType(MediaType.APPLICATION_JSON).content(UPVOTE)
                        .with(as(VOTER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorType").value("COMMENT_NOT_FOUND"));
    }

    @Test
    void removedParent_isNotFound() throws Exception {
        doThrow(new PostNotFoundException(9L)).when(votes).unvote(3L, VOTER);

        mockMvc.perform(delete("/api/comments/3/vote").with(as(VOTER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorType").value("POST_NOT_FOUND"));
    }

    @Test
    void unvote_204_andActorComesFromToken() throws Exception {
        mockMvc.perform(delete("/api/comments/3/vote").with(as(VOTER)))
                .andExpect(status().isNoContent());

        verify(votes).unvote(3L, VOTER);
    }

    @Test
    void requestBodyCannotChooseTheVoter() throws Exception {
        mockMvc.perform(put("/api/comments/3/vote").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":1,\"userId\":1,\"username\":\"boss\"}")
                        .with(as(VOTER)))
                .andExpect(status().isNoContent());

        verify(votes).vote(3L, (short) 1, VOTER);
    }
}
