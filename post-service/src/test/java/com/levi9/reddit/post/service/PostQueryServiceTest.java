package com.levi9.reddit.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.levi9.reddit.post.client.CommunityDirectory;
import com.levi9.reddit.post.dto.CommentDTO;
import com.levi9.reddit.post.dto.FollowingSort;
import com.levi9.reddit.post.dto.PageDTO;
import com.levi9.reddit.post.dto.PostDTO;
import com.levi9.reddit.post.dto.TopPeriod;
import com.levi9.reddit.post.entity.Comment;
import com.levi9.reddit.post.entity.CommentVote;
import com.levi9.reddit.post.entity.CommentVoteId;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.entity.PostVote;
import com.levi9.reddit.post.entity.PostVoteId;
import com.levi9.reddit.post.exception.BadRequestException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.repository.CommentRepository;
import com.levi9.reddit.post.repository.CommentVoteRepository;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.repository.PostVoteRepository;
import com.levi9.reddit.post.storage.ImageStorage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
class PostQueryServiceTest {

    @Mock
    private CommunityDirectory communities;

    @Mock
    private PostRepository posts;

    @Mock
    private PostVoteRepository votes;

    @Mock
    private CommentRepository comments;

    @Mock
    private CommentVoteRepository commentVotes;

    @Mock
    private ImageStorage imageStorage;

    @Mock
    private PlatformTransactionManager transactionManager;

    private static final Instant NOW = Instant.parse("2026-11-18T12:00:00Z");

    private PostQueryService service;

    @BeforeEach
    void setUp() {
        service = new PostQueryService(communities, posts, votes, comments, commentVotes, imageStorage, Clock.fixed(NOW, ZoneOffset.UTC),
                transactionManager);
    }

    @Test
    void findPosts_withoutFilters_returnsAllVisiblePostsNewestFirst() {
        Post post = new Post("Hello", 1L, "luka", 7L, "java");
        when(posts.findByRemovedAtIsNull(any())).thenReturn(page(post));

        PageDTO<PostDTO> result = service.findPosts(null, null, null, null, 0, 20, null);

        assertThat(result.content()).extracting(PostDTO::title).containsExactly("Hello");
        assertThat(result.totalElements()).isEqualTo(1);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(posts).findByRemovedAtIsNull(pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
    }

    @Test
    void findPosts_withViewer_includesTheirVotesFromOneBatch() {
        Post first = new Post("First", 1L, "luka", 7L, "java");
        Post second = new Post("Second", 2L, "ana", 7L, "java");
        ReflectionTestUtils.setField(first, "id", 11L);
        ReflectionTestUtils.setField(second, "id", 12L);
        when(posts.findByRemovedAtIsNull(any())).thenReturn(new PageImpl<>(List.of(first, second),
                PageRequest.of(0, 20), 2));
        when(votes.findAllById(List.of(new PostVoteId(11L, 42L), new PostVoteId(12L, 42L))))
                .thenReturn(List.of(new PostVote(new PostVoteId(11L, 42L), (short) -1)));

        PageDTO<PostDTO> result = service.findPosts(null, null, null, null, 0, 20, 42L);

        assertThat(result.content()).extracting(PostDTO::myVote).containsExactly((short) -1, null);
        verify(votes).findAllById(List.of(new PostVoteId(11L, 42L), new PostVoteId(12L, 42L)));
    }

    @Test
    void findPosts_withoutViewer_doesNotQueryVotes() {
        when(posts.findByRemovedAtIsNull(any())).thenReturn(page(new Post("Hello", 1L, "luka", 7L, "java")));

        PageDTO<PostDTO> result = service.findPosts(null, null, null, null, 0, 20, null);

        assertThat(result.content().getFirst().myVote()).isNull();
        verify(votes, never()).findAllById(any());
    }

    @Test
    void findPosts_withCommunity_filtersByCommunity() {
        when(posts.findByCommunityIdAndRemovedAtIsNull(eq(7L), any())).thenReturn(Page.empty());

        service.findPosts(7L, "  ", null, null, 0, 20, null);

        verify(posts).findByCommunityIdAndRemovedAtIsNull(eq(7L), any());
    }

    @Test
    void findPosts_withQuery_searchesTrimmedTitle() {
        when(posts.findByTitleContainingIgnoreCaseAndRemovedAtIsNull(eq("spring"), any())).thenReturn(Page.empty());

        service.findPosts(null, "  spring ", null, null, 0, 20, null);

        verify(posts).findByTitleContainingIgnoreCaseAndRemovedAtIsNull(eq("spring"), any());
    }

    @Test
    void findPosts_withAuthor_filtersByAuthor() {
        when(posts.findByAuthorIdAndRemovedAtIsNull(eq(2L), any())).thenReturn(Page.empty());

        service.findPosts(null, null, 2L, null, 0, 20, null);

        verify(posts).findByAuthorIdAndRemovedAtIsNull(eq(2L), any());
    }

    @Test
    void findPosts_withAuthorAndOtherFilters_isRejected() {
        assertThatThrownBy(() -> service.findPosts(7L, "spring", 2L, null, 0, 20, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("authorId and authorUsername cannot be combined with each other or with communityId or q");

        verify(posts, never()).findByAuthorIdAndRemovedAtIsNull(any(), any());
    }

    @Test
    void findPosts_withAuthorUsername_filtersByTrimmedName() {
        when(posts.findVisibleByAuthorUsername(eq("ana"), any())).thenReturn(Page.empty());

        service.findPosts(null, null, null, " ana ", 0, 20, null);

        verify(posts).findVisibleByAuthorUsername(eq("ana"), any());
    }

    @Test
    void findPosts_withBothAuthorFilters_isRejected() {
        assertThatThrownBy(() -> service.findPosts(null, null, 2L, "ana", 0, 20, null))
                .isInstanceOf(BadRequestException.class);

        verify(posts, never()).findVisibleByAuthorUsername(any(), any());
    }

    @Test
    void findPosts_withCommunityAndQuery_combinesFilters() {
        when(posts.findByCommunityIdAndTitleContainingIgnoreCaseAndRemovedAtIsNull(eq(7L), eq("spring"), any()))
                .thenReturn(Page.empty());

        service.findPosts(7L, "spring", null, null, 0, 20, null);

        verify(posts).findByCommunityIdAndTitleContainingIgnoreCaseAndRemovedAtIsNull(eq(7L), eq("spring"), any());
    }

    @Test
    void findTop_all_mapsRepositoryResultInOrder() {
        Post best = new Post("Best", 1L, "luka", 7L, "java");
        best.updateScore(50);
        Post second = new Post("Second", 2L, "ana", 7L, "java");
        second.updateScore(10);
        when(posts.findTop10ByRemovedAtIsNullOrderByScoreDescIdDesc()).thenReturn(List.of(best, second));

        List<PostDTO> result = service.findTop(TopPeriod.ALL, null);

        assertThat(result).extracting(PostDTO::title).containsExactly("Best", "Second");
        assertThat(result).extracting(PostDTO::score).containsExactly(50, 10);
    }

    @Test
    void findTop_week_asksForPostsCreatedInTheLastSevenDays() {
        Instant weekAgo = NOW.minus(Duration.ofDays(7));
        Post recent = new Post("Recent", 1L, "luka", 7L, "java");
        when(posts.findTop10ByCreatedAtGreaterThanEqualAndRemovedAtIsNullOrderByScoreDescIdDesc(weekAgo))
                .thenReturn(List.of(recent));

        List<PostDTO> result = service.findTop(TopPeriod.WEEK, null);

        assertThat(result).extracting(PostDTO::title).containsExactly("Recent");
        verify(posts, never()).findTop10ByRemovedAtIsNullOrderByScoreDescIdDesc();
    }

    @Test
    void findFollowing_new_asksForTheJoinedCommunitiesNewestFirst() {
        when(communities.joinedCommunityIds(42L)).thenReturn(List.of(7L, 9L));
        Post joined = new Post("Joined", 1L, "luka", 7L, "java");
        ReflectionTestUtils.setField(joined, "id", 3L);
        when(posts.findByCommunityIdInAndRemovedAtIsNull(eq(List.of(7L, 9L)), any())).thenReturn(page(joined));

        PageDTO<PostDTO> result = service.findFollowing(FollowingSort.NEW, 42L, 0, 20);

        assertThat(result.content()).extracting(PostDTO::title).containsExactly("Joined");
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(posts).findByCommunityIdInAndRemovedAtIsNull(eq(List.of(7L, 9L)), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
    }

    @Test
    void findFollowing_top_ordersByScoreAndKeepsThePage() {
        when(communities.joinedCommunityIds(42L)).thenReturn(List.of(7L, 9L));
        Post post = new Post("Popular", 1L, "luka", 7L, "java");
        ReflectionTestUtils.setField(post, "id", 4L);
        when(posts.findByCommunityIdInAndRemovedAtIsNull(eq(List.of(7L, 9L)), any()))
                .thenReturn(new PageImpl<>(List.of(post), PageRequest.of(1, 10), 11));

        PageDTO<PostDTO> result = service.findFollowing(FollowingSort.TOP, 42L, 1, 10);

        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(10);
        assertThat(result.totalElements()).isEqualTo(11);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(posts).findByCommunityIdInAndRemovedAtIsNull(eq(List.of(7L, 9L)), pageable.capture());
        assertThat(pageable.getValue().getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("score"), Sort.Order.desc("id")));
    }

    @Test
    void findFollowing_withoutJoinedCommunities_returnsAnEmptyPageWithoutQueryingPosts() {
        when(communities.joinedCommunityIds(42L)).thenReturn(List.of());

        PageDTO<PostDTO> result = service.findFollowing(FollowingSort.NEW, 42L, 0, 20);

        assertThat(result.content()).isEmpty();
        assertThat(result.totalElements()).isZero();
        assertThat(result.totalPages()).isZero();
        verify(posts, never()).findByCommunityIdInAndRemovedAtIsNull(any(), any());
    }

    @Test
    void findFollowing_withCaller_includesTheirVote() {
        Post post = new Post("Joined", 1L, "luka", 7L, "java");
        ReflectionTestUtils.setField(post, "id", 5L);
        when(communities.joinedCommunityIds(42L)).thenReturn(List.of(7L));
        when(posts.findByCommunityIdInAndRemovedAtIsNull(eq(List.of(7L)), any())).thenReturn(page(post));
        PostVoteId voteId = new PostVoteId(5L, 42L);
        when(votes.findAllById(List.of(voteId))).thenReturn(List.of(new PostVote(voteId, (short) 1)));

        assertThat(service.findFollowing(FollowingSort.NEW, 42L, 0, 20).content().getFirst().myVote())
                .isEqualTo((short) 1);
    }

    @Test
    void getPost_returnsVisiblePost() {
        Post post = new Post("Hello", 1L, "luka", 7L, "java");
        when(posts.findByIdAndRemovedAtIsNull(5L)).thenReturn(Optional.of(post));

        PostDTO result = service.getPost(5L, null);

        assertThat(result.title()).isEqualTo("Hello");
        assertThat(result.authorUsername()).isEqualTo("luka");
        assertThat(result.communityId()).isEqualTo(7L);
    }

    @Test
    void getPost_withViewer_includesTheirVote() {
        Post post = new Post("Hello", 1L, "luka", 7L, "java");
        ReflectionTestUtils.setField(post, "id", 5L);
        when(posts.findByIdAndRemovedAtIsNull(5L)).thenReturn(Optional.of(post));
        PostVoteId voteId = new PostVoteId(5L, 42L);
        when(votes.findById(voteId)).thenReturn(Optional.of(new PostVote(voteId, (short) 1)));

        assertThat(service.getPost(5L, 42L).myVote()).isEqualTo((short) 1);
    }

    @Test
    void getPost_missingOrRemoved_throwsNotFound() {
        when(posts.findByIdAndRemovedAtIsNull(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getPost(5L, null)).isInstanceOf(PostNotFoundException.class);
    }

    @Test
    void findComments_ofVisiblePost_returnsComments() {
        Comment comment = new Comment(5L, 2L, "ana", "Nice post");
        when(posts.existsByIdAndRemovedAtIsNull(5L)).thenReturn(true);
        when(comments.findByPostIdAndRemovedAtIsNull(eq(5L), any())).thenReturn(page(comment));

        PageDTO<CommentDTO> result = service.findComments(5L, 0, 20, null);

        assertThat(result.content()).extracting(CommentDTO::content).containsExactly("Nice post");
        assertThat(result.content().getFirst().myVote()).isNull();
        verify(commentVotes, never()).findByIdUserIdAndIdCommentIdIn(any(), any());
    }

    @Test
    void findComments_withViewer_includesTheirVotesFromOneBatch() {
        Comment first = new Comment(5L, 2L, "ana", "First");
        Comment second = new Comment(5L, 3L, "luka", "Second");
        ReflectionTestUtils.setField(first, "id", 11L);
        ReflectionTestUtils.setField(second, "id", 12L);
        when(posts.existsByIdAndRemovedAtIsNull(5L)).thenReturn(true);
        when(comments.findByPostIdAndRemovedAtIsNull(eq(5L), any()))
                .thenReturn(new PageImpl<>(List.of(first, second), PageRequest.of(0, 20), 2));
        when(commentVotes.findByIdUserIdAndIdCommentIdIn(42L, List.of(11L, 12L)))
                .thenReturn(List.of(new CommentVote(new CommentVoteId(11L, 42L), (short) -1)));

        PageDTO<CommentDTO> result = service.findComments(5L, 0, 20, 42L);

        assertThat(result.content()).extracting(CommentDTO::myVote).containsExactly((short) -1, null);
        verify(commentVotes).findByIdUserIdAndIdCommentIdIn(42L, List.of(11L, 12L));
    }

    @Test
    void findComments_emptyPageDoesNotQueryVotes() {
        when(posts.existsByIdAndRemovedAtIsNull(5L)).thenReturn(true);
        when(comments.findByPostIdAndRemovedAtIsNull(eq(5L), any())).thenReturn(Page.empty());

        assertThat(service.findComments(5L, 0, 20, 42L).content()).isEmpty();
        verify(commentVotes, never()).findByIdUserIdAndIdCommentIdIn(any(), any());
    }

    @Test
    void findComments_ofMissingPost_throwsNotFoundWithoutQueryingComments() {
        when(posts.existsByIdAndRemovedAtIsNull(5L)).thenReturn(false);

        assertThatThrownBy(() -> service.findComments(5L, 0, 20, null)).isInstanceOf(PostNotFoundException.class);
        verify(comments, never()).findByPostIdAndRemovedAtIsNull(any(), any());
    }

    private static <T> Page<T> page(T item) {
        return new PageImpl<>(List.of(item), PageRequest.of(0, 20), 1);
    }
}
