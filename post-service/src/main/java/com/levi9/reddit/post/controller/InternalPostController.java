package com.levi9.reddit.post.controller;

import com.levi9.reddit.post.service.PostRemovalService;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service writes for community-service. Private network only; never routed through the gateway. */
@Hidden
@RestController
@RequestMapping("/internal/posts")
@Tag(name = "Internal posts")
@RequiredArgsConstructor
public class InternalPostController {
    private final PostRemovalService postRemovalService;

    /**
     * Soft-removes the community's posts, so a shutdown also takes them off every feed. {@code X-Actor-Id} is the
     * id recorded as {@code removed_by} on the posts; no access token is checked on internal calls.
     */
    @PostMapping("/communities/{communityId}/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Soft-remove all posts of a shut-down community (internal, no token)")
    public void removePostsOfCommunity(@PathVariable long communityId,
                                       @RequestHeader("X-Actor-Id") long actorId) {
        postRemovalService.removeAllInCommunity(communityId, actorId);
    }
}
