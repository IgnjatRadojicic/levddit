package com.levi9.reddit.post.controller;

import com.levi9.reddit.post.dto.CommentDTO;
import com.levi9.reddit.post.dto.CreateCommentDTO;
import com.levi9.reddit.post.dto.VoteRequest;
import com.levi9.reddit.post.service.CommentCommandService;
import com.levi9.reddit.post.service.CommentVoteService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class CommentController {
    private final CommentCommandService comments;
    private final CommentVoteService votes;

    @PostMapping("/api/posts/{postId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentDTO create(@PathVariable long postId, @Valid @RequestBody CreateCommentDTO request,
                             @AuthenticationPrincipal Jwt jwt) {
        return comments.create(postId, request, Actors.from(jwt));
    }

    @DeleteMapping("/api/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long commentId, @AuthenticationPrincipal Jwt jwt) {
        comments.delete(commentId, Actors.from(jwt));
    }

    @PutMapping("/api/comments/{commentId}/vote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Upvote (1) or downvote (-1) a comment. Repeating the same vote is harmless. "
            + "422 on your own comment or an invalid value, 404 if the comment or parent post is missing or removed")
    public void vote(@PathVariable long commentId, @Valid @RequestBody VoteRequest request,
                     @AuthenticationPrincipal Jwt jwt) {
        votes.vote(commentId, request.value(), Actors.from(jwt));
    }

    @DeleteMapping("/api/comments/{commentId}/vote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Take your comment vote back. 204 even if there was no vote, "
            + "404 if the comment or parent post is missing or removed")
    public void unvote(@PathVariable long commentId, @AuthenticationPrincipal Jwt jwt) {
        votes.unvote(commentId, Actors.from(jwt));
    }
}
