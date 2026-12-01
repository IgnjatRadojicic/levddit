package com.levi9.reddit.community.controller;

import com.levi9.reddit.community.dto.CommunityDTO;
import com.levi9.reddit.community.dto.AdminCommunityDTO;
import com.levi9.reddit.community.dto.CommunityDetailDTO;
import com.levi9.reddit.community.dto.CommunityMembershipDTO;
import com.levi9.reddit.community.dto.CommunitySort;
import com.levi9.reddit.community.dto.CreateCommunityDTO;
import com.levi9.reddit.community.dto.PageDTO;
import com.levi9.reddit.community.dto.UpdateCommunityDTO;
import com.levi9.reddit.community.entity.Community;
import com.levi9.reddit.community.service.CommunityMembershipService;
import com.levi9.reddit.community.service.CommunityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/communities")
@Tag(name = "Communities")
@RequiredArgsConstructor
public class CommunityController {
    private final CommunityService communityService;
    private final CommunityMembershipService membershipService;

    @GetMapping
    @Operation(summary = "Active communities, paginated; each item has its name, member count and whether the caller joined")
    public PageDTO<CommunityDTO> findCommunities(
            @RequestParam(defaultValue = "new")
            @Pattern(regexp = "(?i)new|top", message = "sort must be new or top") String sort,
            @RequestParam(required = false) @Size(max = 50) String name,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal Jwt jwt) {
        return communityService.findCommunities(
                CommunitySort.valueOf(sort.toUpperCase(Locale.ROOT)), name, page, size, viewerId(jwt));
    }

    /** The presence of {@code inactive} selects this ADMIN handler: true, false, or all. */
    @GetMapping(params = "inactive")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "ADMIN: inactive=true for inactive, false for active, all for both; sort=new|top")
    public PageDTO<AdminCommunityDTO> findCommunitiesForAdmin(
            @RequestParam @Pattern(regexp = "true|false|all", message = "inactive must be true, false or all") String inactive,
            @RequestParam(defaultValue = "new")
            @Pattern(regexp = "(?i)new|top", message = "sort must be new or top") String sort,
            @RequestParam(required = false) @Size(max = 50) String name,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        CommunitySort ordering = CommunitySort.valueOf(sort.toUpperCase(Locale.ROOT));
        Boolean active = inactive.equals("all") ? null : inactive.equals("false");
        return communityService.findAdminCommunities(active, ordering, name, page, size);
    }

    private static long userId(Jwt jwt) {
        String subject = jwt.getSubject();
        assert subject != null;
        return Long.parseLong(subject);
    }

    /** Public routes serve visitors too: without a session there is no token and the viewer is null. */
    private static Long viewerId(Jwt jwt) {
        return jwt == null ? null : userId(jwt);
    }

    @GetMapping("/{name}")
    @Operation(summary = "A single community with all its details and whether the caller joined; 404 if it doesn't exist or is inactive")
    public CommunityDetailDTO getCommunity(@PathVariable @Size(max = 50) String name,
                                           @AuthenticationPrincipal Jwt jwt) {
        return communityService.getCommunity(name, viewerId(jwt));
    }

    @GetMapping("/members/me")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "The caller's joined communities, most recently joined first; active only")
    public PageDTO<CommunityDTO> myCommunities(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal Jwt jwt) {
        return membershipService.findMyCommunities(userId(jwt), page, size);
    }

    @PutMapping("/{name}/members/me")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Join a community; calling it twice is harmless")
    public ResponseEntity<Void> join(@PathVariable @Size(max = 50) String name,
                                     @AuthenticationPrincipal Jwt jwt) {
        membershipService.join(name, userId(jwt));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{name}/members/me")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Leave a community; leaving when not a member is harmless")
    public ResponseEntity<Void> leave(@PathVariable @Size(max = 50) String name,
                                      @AuthenticationPrincipal Jwt jwt) {
        membershipService.leave(name, userId(jwt));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{name}/members/me")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Whether the caller has joined the community")
    public CommunityMembershipDTO myMembership(@PathVariable @Size(max = 50) String name,
                                               @AuthenticationPrincipal Jwt jwt) {
        return new CommunityMembershipDTO(membershipService.isMember(name, userId(jwt)));
    }


    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a community (ADMIN)")
    public CommunityDetailDTO create(
            @Valid @RequestBody CreateCommunityDTO request,
            @AuthenticationPrincipal Jwt jwt) {
        return communityService.create(request.name(), request.description(), userId(jwt));
    }

    @PatchMapping("/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Edit the description of a community (ADMIN); the name never changes")
    public void updateDescription(
            @PathVariable @Pattern(regexp = Community.NAME_PATTERN) String name,
            @Valid @RequestBody UpdateCommunityDTO request) {
        communityService.updateDescription(name, request.description());
    }

    @DeleteMapping("/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Permanently shut down a community (ADMIN): its posts are removed and no row is deleted")
    public void deactivate(@PathVariable @Pattern(regexp = Community.NAME_PATTERN) String name,
                           @AuthenticationPrincipal Jwt jwt) {
        communityService.deactivate(name, userId(jwt));
    }
}
