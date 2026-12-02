package com.levi9.reddit.post.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.levi9.reddit.post.dto.CommentDTO;
import com.levi9.reddit.post.dto.FollowingSort;
import com.levi9.reddit.post.exception.BadRequestException;
import com.levi9.reddit.post.exception.ErrorType;
import com.levi9.reddit.post.dto.PageDTO;
import com.levi9.reddit.post.dto.PostDTO;
import com.levi9.reddit.post.dto.PostImageDTO;
import com.levi9.reddit.post.dto.TopPeriod;
import com.levi9.reddit.post.exception.ImageNotFoundException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.security.SecurityConfig;
import com.levi9.reddit.post.service.PostCommandService;
import com.levi9.reddit.post.service.PostQueryService;
import com.levi9.reddit.post.service.PostVoteService;
import com.levi9.reddit.post.storage.ImageStorage.StoredImage;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PostController.class)
@Import(SecurityConfig.class)
class PostControllerTest {

    private static final Instant CREATED = Instant.parse("2026-11-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PostQueryService postQueryService;

    @MockitoBean
    private PostCommandService postCommandService;

    @MockitoBean
    private PostVoteService postVoteService;

    @Test
    void findPosts_isPublicAndUsesDefaultPaging() throws Exception {
        PostDTO post = new PostDTO(1L, "Hello", "Body", 2L, "luka", 7L, "java", 3, 0, CREATED, null, List.of());
        when(postQueryService.findPosts(null, null, null, null, 0, 20, null)).thenReturn(new PageDTO<>(List.of(post), 0, 20, 1, 1));

        mockMvc.perform(get("/api/posts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Hello"))
                .andExpect(jsonPath("$.content[0].authorUsername").value("luka"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void getPost_listsImagesWithUrls() throws Exception {
        when(postQueryService.getPost(1L, null)).thenReturn(new PostDTO(1L, "Hello", "Body", 2L, "luka", 7L, "java", 3, 0,
                CREATED, null, List.of(new PostImageDTO(10L, "/api/posts/1/images/10", "/api/posts/1/images/10/preview"))));

        mockMvc.perform(get("/api/posts/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images.length()").value(1))
                .andExpect(jsonPath("$.images[0].id").value(10))
                .andExpect(jsonPath("$.images[0].url").value("/api/posts/1/images/10"))
                .andExpect(jsonPath("$.images[0].previewUrl").value("/api/posts/1/images/10/preview"));
    }

    @Test
    void getPost_withoutImages_hasEmptyArray() throws Exception {
        when(postQueryService.getPost(1L, null))
                .thenReturn(new PostDTO(1L, "Hello", "Body", 2L, "luka", 7L, "java", 3, 0, CREATED, null, null));

        mockMvc.perform(get("/api/posts/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images").isArray())
                .andExpect(jsonPath("$.images").isEmpty());
    }

    @Test
    void getImage_isPublic_servesBytesWithTypeAndCacheHeaders() throws Exception {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G'};
        when(postQueryService.getImage(1L, 10L)).thenReturn(new StoredImage(png, "image/png"));

        mockMvc.perform(get("/api/posts/1/images/10"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(png))
                .andExpect(header().string("Cache-Control", "max-age=86400, public"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void getImagePreview_isPublicAndHasTheSameCacheHeaders() throws Exception {
        byte[] preview = {1, 2, 3};
        when(postQueryService.getImagePreview(1L, 10L)).thenReturn(new StoredImage(preview, "image/png"));
        mockMvc.perform(get("/api/posts/1/images/10/preview"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(preview))
                .andExpect(header().string("Cache-Control", "max-age=86400, public"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void getImage_missing_isNotFound() throws Exception {
        when(postQueryService.getImage(1L, 99L)).thenThrow(new ImageNotFoundException(1L, 99L));

        mockMvc.perform(get("/api/posts/1/images/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorType").value("IMAGE_NOT_FOUND"));
    }

    @Test
    void findPosts_passesFiltersAndPaging() throws Exception {
        when(postQueryService.findPosts(7L, "spring", null, null, 2, 10, null)).thenReturn(new PageDTO<>(List.of(), 2, 10, 0, 0));

        mockMvc.perform(get("/api/posts").param("communityId", "7").param("q", "spring")
                        .param("page", "2").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(10));
    }

    @Test
    void findPosts_passesAuthorIdToTheQuery() throws Exception {
        when(postQueryService.findPosts(null, null, 1L, null, 0, 20, null)).thenReturn(new PageDTO<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/posts").param("authorId", "1"))
                .andExpect(status().isOk());

        verify(postQueryService).findPosts(null, null, 1L, null, 0, 20, null);
    }

    @Test
    void findPosts_passesAuthorUsernameToTheQuery() throws Exception {
        when(postQueryService.findPosts(null, null, null, "ana", 0, 20, null)).thenReturn(new PageDTO<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/posts").param("authorUsername", "ana"))
                .andExpect(status().isOk());

        verify(postQueryService).findPosts(null, null, null, "ana", 0, 20, null);
    }

    @Test
    void findPosts_withAuthorAndCommunity_returnsBadRequest() throws Exception {
        when(postQueryService.findPosts(any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenThrow(new BadRequestException(ErrorType.INVALID_QUERY_PARAMETERS,
                        "authorId and authorUsername cannot be combined with each other or with communityId or q"));

        mockMvc.perform(get("/api/posts").param("authorId", "1").param("communityId", "7"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorType").value("INVALID_QUERY_PARAMETERS"));
    }

    @Test
    void findPosts_withTooLargePageSize_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/posts").param("size", "1000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Request validation failed"))
                .andExpect(jsonPath("$.errors[0].field").value("size"));

        verifyNoInteractions(postQueryService);
    }

    @Test
    void findPosts_withNonNumericPage_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/posts").param("page", "abc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void findTop_withoutPeriod_isPublicAndDefaultsToAllTime() throws Exception {
        PostDTO post = new PostDTO(1L, "Hello", "Body", 2L, "luka", 7L, "java", 42, 0, CREATED, null, List.of());
        when(postQueryService.findTop(TopPeriod.ALL, null)).thenReturn(List.of(post));

        mockMvc.perform(get("/api/posts/top"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Hello"))
                .andExpect(jsonPath("$[0].score").value(42));
    }

    @Test
    void findTop_withWeekPeriod_passesWeek() throws Exception {
        PostDTO post = new PostDTO(1L, "Fresh", "Body", 2L, "luka", 7L, "java", 5, 0, CREATED, null, List.of());
        when(postQueryService.findTop(TopPeriod.WEEK, null)).thenReturn(List.of(post));

        mockMvc.perform(get("/api/posts/top").param("period", "WEEK"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Fresh"));
    }

    @Test
    void findTop_withUnknownPeriod_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/posts/top").param("period", "YEAR"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(postQueryService);
    }

    @Test
    void findFollowing_withoutOptions_usesTheCallerAndDefaultsToNew() throws Exception {
        when(postQueryService.findFollowing(FollowingSort.NEW, 42L, 0, 20))
                .thenReturn(new PageDTO<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/posts/following").with(asUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        verify(postQueryService).findFollowing(FollowingSort.NEW, 42L, 0, 20);
    }

    @Test
    void findFollowing_passesSortAndPaging() throws Exception {
        when(postQueryService.findFollowing(FollowingSort.TOP, 42L, 2, 10))
                .thenReturn(new PageDTO<>(List.of(), 2, 10, 0, 0));

        mockMvc.perform(get("/api/posts/following").with(asUser())
                        .param("sort", "top").param("page", "2").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(10));

        verify(postQueryService).findFollowing(FollowingSort.TOP, 42L, 2, 10);
    }

    @Test
    void findFollowing_withoutToken_isUnauthorized() throws Exception {
        mockMvc.perform(get("/api/posts/following"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(postQueryService);
    }

    @Test
    void findFollowing_withUnknownSort_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/posts/following").with(asUser())
                        .param("sort", "hot"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(postQueryService);
    }

    @Test
    void getPost_returnsPost() throws Exception {
        when(postQueryService.getPost(1L, null))
                .thenReturn(new PostDTO(1L, "Hello", "Body", 2L, "luka", 7L, "java", 3, 0, CREATED, null, List.of()));

        mockMvc.perform(get("/api/posts/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.content").value("Body"));
    }

    @Test
    void getPost_withToken_passesViewerIdAndShowsMyVote() throws Exception {
        when(postQueryService.getPost(1L, 42L)).thenReturn(new PostDTO(1L, "Hello", "Body", 2L, "luka", 7L,
                "java", 3, 0, CREATED, null, List.of(), (short) 1));

        mockMvc.perform(get("/api/posts/1").with(jwt().jwt(j -> j.subject("42"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myVote").value(1));

        verify(postQueryService).getPost(1L, 42L);
    }

    @Test
    void getPost_notFound_returnsProblemDetail() throws Exception {
        when(postQueryService.getPost(99L, null)).thenThrow(new PostNotFoundException(99L));

        mockMvc.perform(get("/api/posts/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.errorType").value("POST_NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Post not found: 99"));
    }

    @Test
    void findComments_returnsComments() throws Exception {
        CommentDTO comment = new CommentDTO(10L, 1L, 2L, "ana", "Nice", 0, CREATED, null);
        when(postQueryService.findComments(1L, 0, 20, null)).thenReturn(new PageDTO<>(List.of(comment), 0, 20, 1, 1));

        mockMvc.perform(get("/api/posts/1/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].content").value("Nice"));
    }

    @Test
    void findComments_withToken_passesViewerIdAndShowsVote() throws Exception {
        CommentDTO comment = new CommentDTO(10L, 1L, 2L, "ana", "Nice", 1, CREATED, (short) 1);
        when(postQueryService.findComments(1L, 0, 20, 42L))
                .thenReturn(new PageDTO<>(List.of(comment), 0, 20, 1, 1));

        mockMvc.perform(get("/api/posts/1/comments").with(jwt().jwt(j -> j.subject("42"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].myVote").value(1));
    }

    @Test
    void findComments_ofMissingPost_returnsNotFound() throws Exception {
        when(postQueryService.findComments(any(), anyInt(), anyInt(), any())).thenThrow(new PostNotFoundException(99L));

        mockMvc.perform(get("/api/posts/99/comments"))
                .andExpect(status().isNotFound());
    }

    private static JwtRequestPostProcessor asUser() {
        return jwt().jwt(j -> j.subject("42")
                .claim("username", "demo")
                .claim("roles", List.of("USER")));
    }
}
