package com.levi9.reddit.post.service;

import com.levi9.reddit.post.client.CommunityDirectory;
import com.levi9.reddit.post.dto.CommentDTO;
import com.levi9.reddit.post.dto.FollowingSort;
import com.levi9.reddit.post.dto.PageDTO;
import com.levi9.reddit.post.dto.PostDTO;
import com.levi9.reddit.post.dto.TopPeriod;
import com.levi9.reddit.post.entity.Comment;
import com.levi9.reddit.post.entity.CommentVote;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.entity.PostImage;
import com.levi9.reddit.post.entity.PostVote;
import com.levi9.reddit.post.entity.PostVoteId;
import com.levi9.reddit.post.exception.BadRequestException;
import com.levi9.reddit.post.exception.ErrorType;
import com.levi9.reddit.post.exception.ImageNotFoundException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.repository.CommentRepository;
import com.levi9.reddit.post.repository.CommentVoteRepository;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.repository.PostVoteRepository;
import com.levi9.reddit.post.storage.ImageStorage.StoredImage;
import com.levi9.reddit.post.storage.ImageStorage;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Read-only queries for posts and comments. Removed posts and comments are never returned. */
@Service
@Transactional(readOnly = true)
@Slf4j
@RequiredArgsConstructor
public class PostQueryService {
    // id breaks ties, so two rows with the same value never swap places between pages.
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    private static final Sort TOP_FIRST = Sort.by(Sort.Order.desc("score"), Sort.Order.desc("id"));

    private static final Duration WEEK = Duration.ofDays(7);

    private final CommunityDirectory communities;
    private final PostRepository posts;
    private final PostVoteRepository votes;
    private final CommentRepository comments;
    private final CommentVoteRepository commentVotes;
    private final ImageStorage imageStorage;
    private final Clock clock;
    private final PlatformTransactionManager transactionManager;

    /**
     * Newest posts first. communityId and query are optional and can be combined. authorId and authorUsername
     * each pick one user's posts and stand alone: neither can be combined with any other filter.
     *
     * @param communityId    only posts of this community, or {@code null} for all communities
     * @param query          text the title must contain (case-insensitive), or {@code null}/blank for no search
     * @param authorId       only posts by this author, or {@code null} for everyone
     * @param authorUsername only posts by this author (any case), or {@code null} for everyone; a profile page
     *                       knows the name from its address, so it can ask for the posts without the id
     * @throws BadRequestException when an author filter is combined with any other filter
     */
    public PageDTO<PostDTO> findPosts(
            Long communityId, String query, Long authorId, String authorUsername, int page, int size, Long viewerId) {
        Pageable pageable = PageRequest.of(page, size, NEWEST_FIRST);
        String title = query == null || query.isBlank() ? null : query.strip();
        String username = authorUsername == null || authorUsername.isBlank() ? null : authorUsername.strip();

        boolean byId = authorId != null;
        boolean byName = username != null;
        if ((byId || byName) && (byId && byName || communityId != null || title != null)) {
            throw new BadRequestException(ErrorType.INVALID_QUERY_PARAMETERS,
                    "authorId and authorUsername cannot be combined with each other or with communityId or q");
        }

        Page<Post> result;
        if (authorId != null) {
            result = posts.findByAuthorIdAndRemovedAtIsNull(authorId, pageable);
        } else if (username != null) {
            result = posts.findVisibleByAuthorUsername(username, pageable);
        } else if (communityId != null && title != null) {
            result = posts.findByCommunityIdAndTitleContainingIgnoreCaseAndRemovedAtIsNull(communityId, title, pageable);
        } else if (communityId != null) {
            result = posts.findByCommunityIdAndRemovedAtIsNull(communityId, pageable);
        } else if (title != null) {
            result = posts.findByTitleContainingIgnoreCaseAndRemovedAtIsNull(title, pageable);
        } else {
            result = posts.findByRemovedAtIsNull(pageable);
        }
        Map<Long, Short> myVotes = votesFor(viewerId, result.getContent());
        return toPage(result, post -> PostMapper.toResponse(post, myVotes.get(post.getId())));
    }

    /**
     * The 10 posts with the highest score. Removed posts don't count.
     * {@link TopPeriod#WEEK} looks only at posts created in the last 7 days.
     */
    public List<PostDTO> findTop(TopPeriod period, Long viewerId) {
        List<Post> top = switch (period) {
            case ALL -> posts.findTop10ByRemovedAtIsNullOrderByScoreDescIdDesc();
            case WEEK -> posts.findTop10ByCreatedAtGreaterThanEqualAndRemovedAtIsNullOrderByScoreDescIdDesc(
                    clock.instant().minus(WEEK));
        };
        Map<Long, Short> myVotes = votesFor(viewerId, top);
        return top.stream().map(post -> PostMapper.toResponse(post, myVotes.get(post.getId()))).toList();
    }

    /**
     * A page of visible posts from the communities the caller has joined, newest first or by score. The
     * community ids come from community-service; an empty membership list is an empty page, not an error.
     *
     * <p>No database connection is held while community-service answers: {@code SUPPORTS} replaces the class-wide
     * read-only transaction, so the HTTP call runs outside any transaction, and the posts, votes and images are read
     * afterwards in one short read-only transaction. {@code SUPPORTS} rather than {@code NOT_SUPPORTED}, so a caller's
     * existing transaction (a rollback-only test's, for one) is joined instead of suspended.
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public PageDTO<PostDTO> findFollowing(FollowingSort sort, long userId, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, sort == FollowingSort.TOP ? TOP_FIRST : NEWEST_FIRST);
        List<Long> communityIds = communities.joinedCommunityIds(userId);
        if (communityIds.isEmpty()) {
            return toPage(Page.<Post>empty(pageable), PostMapper::toResponse);
        }
        TransactionTemplate readOnly = new TransactionTemplate(transactionManager);
        readOnly.setReadOnly(true);
        return readOnly.execute(status -> {
            Page<Post> result = posts.findByCommunityIdInAndRemovedAtIsNull(communityIds, pageable);
            Map<Long, Short> myVotes = votesFor(userId, result.getContent());
            return toPage(result, post -> PostMapper.toResponse(post, myVotes.get(post.getId())));
        });
    }

    public PostDTO getPost(Long id, Long viewerId) {
        return posts.findByIdAndRemovedAtIsNull(id)
                .map(post -> PostMapper.toResponse(post, voteOf(viewerId, post.getId())))
                .orElseThrow(() -> new PostNotFoundException(id));
    }

    // One query for a whole page, so myVote never costs one round trip per post.
    private Map<Long, Short> votesFor(Long viewerId, List<Post> page) {
        if (viewerId == null || page.isEmpty()) {
            return new HashMap<>(); // get(null) must return null, not throw
        }
        List<PostVoteId> ids = page.stream().map(post -> new PostVoteId(post.getId(), viewerId)).toList();
        return votes.findAllById(ids).stream()
                .collect(Collectors.toMap(vote -> vote.getId().getPostId(), PostVote::getValue));
    }

    private Short voteOf(Long viewerId, Long postId) {
        if (viewerId == null) {
            return null;
        }
        return votes.findById(new PostVoteId(postId, viewerId)).map(PostVote::getValue).orElse(null);
    }

    /**
     * The file of one image of a visible post. Images of a removed post disappear together with the post.
     *
     * @throws PostNotFoundException  the post is missing or removed
     * @throws ImageNotFoundException the post has no such image, or its file is missing from storage
     */
    public StoredImage getImage(Long postId, Long imageId) {
        return getImage(postId, imageId, false);
    }

    public StoredImage getImagePreview(Long postId, Long imageId) {
        return getImage(postId, imageId, true);
    }

    private StoredImage getImage(Long postId, Long imageId, boolean preview) {
        Post post = posts.findByIdAndRemovedAtIsNull(postId).orElseThrow(() -> new PostNotFoundException(postId));
        PostImage image = post.getImages().stream()
                .filter(candidate -> candidate.getId().equals(imageId))
                .findFirst()
                .orElseThrow(() -> new ImageNotFoundException(postId, imageId));
        if (preview) {
            var storedPreview = imageStorage.load(ImageStorage.previewKey(image.getS3Key()));
            if (storedPreview.isPresent()) return storedPreview.get();
        }
        return imageStorage.load(image.getS3Key()).orElseThrow(() -> {
            // The database says the file exists: worth a look, but for the caller it's simply not there.
            log.warn("Image {} of post {} is missing from storage (key {})", imageId, postId, image.getS3Key());
            return new ImageNotFoundException(postId, imageId);
        });
    }

    /** Comments of a visible post, newest first. 404 if the post itself is missing or removed. */
    public PageDTO<CommentDTO> findComments(Long postId, int page, int size, Long viewerId) {
        if (!posts.existsByIdAndRemovedAtIsNull(postId)) {
            throw new PostNotFoundException(postId);
        }
        Page<Comment> result = comments.findByPostIdAndRemovedAtIsNull(postId, PageRequest.of(page, size, NEWEST_FIRST));
        Map<Long, Short> myVotes = commentVotesFor(viewerId, result.getContent());
        return toPage(result, comment -> CommentMapper.toResponse(comment, myVotes.get(comment.getId())));
    }

    private Map<Long, Short> commentVotesFor(Long viewerId, List<Comment> page) {
        if (viewerId == null || page.isEmpty()) {
            return new HashMap<>();
        }
        List<Long> ids = page.stream().map(Comment::getId).toList();
        return commentVotes.findByIdUserIdAndIdCommentIdIn(viewerId, ids).stream()
                .collect(Collectors.toMap(vote -> vote.getId().getCommentId(), CommentVote::getValue));
    }

    private static <E, R> PageDTO<R> toPage(Page<E> page, Function<E, R> mapper) {
        return new PageDTO<>(
                page.getContent().stream().map(mapper).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }

}
