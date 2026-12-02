package com.levi9.reddit.post.controller;

import lombok.RequiredArgsConstructor;
import com.levi9.reddit.post.dto.CommentDTO;
import com.levi9.reddit.post.dto.CreatePostDTO;
import com.levi9.reddit.post.dto.EditPostDTO;
import com.levi9.reddit.post.dto.FollowingSort;
import com.levi9.reddit.post.dto.PageDTO;
import com.levi9.reddit.post.dto.PostDTO;
import com.levi9.reddit.post.dto.TopPeriod;
import com.levi9.reddit.post.dto.VoteRequest;
import com.levi9.reddit.post.service.PostCommandService;
import com.levi9.reddit.post.service.PostQueryService;
import com.levi9.reddit.post.service.PostVoteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.UncheckedIOException;
import com.levi9.reddit.post.storage.ImageStorage.StoredImage;
import java.net.URI;
import java.time.Duration;
import java.util.Locale;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/posts")
@Tag(name = "Posts")
@RequiredArgsConstructor
public class PostController {
    private static final Duration IMAGE_CACHE = Duration.ofDays(1);

    private final PostQueryService postQueryService;
    private final PostCommandService postCommandService;
    private final PostVoteService postVoteService;

    @GetMapping
    @Operation(summary = "Latest posts, optionally filtered by community, author or title")
    public PageDTO<PostDTO> findPosts(
            @RequestParam(required = false) Long communityId,
            @RequestParam(required = false) @Size(max = 300) String q,
            @RequestParam(required = false) @Min(1) Long authorId,
            @RequestParam(required = false) @Size(max = 30) String authorUsername,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal Jwt jwt) {
        return postQueryService.findPosts(communityId, q, authorId, authorUsername, page, size, Actors.idOrNull(jwt));
    }

    @GetMapping("/top")
    @Operation(summary = "Top 10 posts by score: of all time, or only posts created in the last 7 days")
    public List<PostDTO> findTop(@RequestParam(defaultValue = "ALL") TopPeriod period,
                                 @AuthenticationPrincipal Jwt jwt) {
        return postQueryService.findTop(period, Actors.idOrNull(jwt));
    }

    @GetMapping("/following")
    @Operation(summary = "Posts from the communities you've joined: sort=new (default) or top, paginated. Requires a token")
    public PageDTO<PostDTO> findFollowing(
            @RequestParam(defaultValue = "new")
            @Pattern(regexp = "(?i)new|top", message = "sort must be new or top") String sort,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal Jwt jwt) {
        FollowingSort ordering = FollowingSort.valueOf(sort.toUpperCase(Locale.ROOT));
        return postQueryService.findFollowing(ordering, Actors.from(jwt).id(), page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "A single post; 404 if it doesn't exist or was removed")
    public PostDTO getPost(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        return postQueryService.getPost(id, Actors.idOrNull(jwt));
    }

    @GetMapping("/{id}/comments")
    @Operation(summary = "Comments of a post, newest first")
    public PageDTO<CommentDTO> findComments(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal Jwt jwt) {
        return postQueryService.findComments(id, page, size, Actors.idOrNull(jwt));
    }

    // The bucket is private: image files are served through here, which also hides them with their post.
    // A file under a key never changes, so browsers may cache it. One day (not "forever") so that removing a post
    // also takes its images out of caches reasonably soon.
    @GetMapping("/{id}/images/{imageId}")
    @Operation(summary = "The file of one image of a post; 404 if the post is missing or removed, or has no such image")
    public ResponseEntity<byte[]> getImage(@PathVariable long id, @PathVariable long imageId) {
        StoredImage image = postQueryService.getImage(id, imageId);
        return imageResponse(image);
    }

    @GetMapping("/{id}/images/{imageId}/preview")
    @Operation(summary = "A feed-sized preview of an image, or its original when no preview exists")
    public ResponseEntity<byte[]> getImagePreview(@PathVariable long id, @PathVariable long imageId) {
        return imageResponse(postQueryService.getImagePreview(id, imageId));
    }

    private ResponseEntity<byte[]> imageResponse(StoredImage image) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.maxAge(IMAGE_CACHE).cachePublic())
                .header("X-Content-Type-Options", "nosniff") // never let a browser guess another type
                .body(image.content());
    }

    // Multipart, as the endpoints doc specifies: the "post" part is JSON (Content-Type: application/json), and
    // "images" may repeat up to 3 times. Empty file parts (an untouched file input) are ignored.
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Create a post (member of the community). Multipart: a JSON part named \"post\" and up to "
            + "3 \"images\" (JPEG or PNG, 5 MB each); 201 with Location. 403 if not a member, "
            + "422 if the community is missing or shut down or an image is rejected, 413 if a file is too large")
    public ResponseEntity<PostDTO> create(
            @Valid @RequestPart("post") CreatePostDTO request,
            @RequestPart(name = "images", required = false) List<MultipartFile> images,
            @AuthenticationPrincipal Jwt jwt) {
        PostDTO created = postCommandService.create(request, bytesOf(images), Actors.from(jwt));
        return ResponseEntity.created(URI.create("/api/posts/" + created.id())).body(created);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Edit title and content (author only). 403 if not the author, 404 if missing or removed")
    public PostDTO edit(
            @PathVariable long id,
            @Valid @RequestBody EditPostDTO request,
            @AuthenticationPrincipal Jwt jwt) {
        return postCommandService.edit(id, request, Actors.from(jwt));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Soft remove (author or ADMIN). 204, also if already removed. 403 otherwise, 404 if missing")
    public void delete(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        postCommandService.delete(id, Actors.from(jwt));
    }

    @PutMapping("/{id}/vote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Upvote (1) or downvote (-1) a post. 422 on your own post or an invalid value, "
            + "404 if missing or removed")
    public void vote(@PathVariable long id, @Valid @RequestBody VoteRequest request,
                     @AuthenticationPrincipal Jwt jwt) {
        postVoteService.vote(id, request.value(), Actors.from(jwt));
    }

    @DeleteMapping("/{id}/vote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Take your vote back. 204 even if there was no vote, 404 if missing or removed")
    public void unvote(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        postVoteService.unvote(id, Actors.from(jwt));
    }

    private static List<byte[]> bytesOf(List<MultipartFile> files) {
        if (files == null) {
            return List.of();
        }
        return files.stream()
                .filter(file -> !file.isEmpty())
                .map(PostController::bytesOf)
                .toList();
    }

    private static byte[] bytesOf(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read uploaded file", e);
        }
    }
}
