package com.levi9.reddit.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.levi9.reddit.post.client.CommunityDirectory;
import com.levi9.reddit.post.dto.CreatePostDTO;
import com.levi9.reddit.post.dto.EditPostDTO;
import com.levi9.reddit.post.dto.PostDTO;
import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.CommunityPostBarrier;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.entity.TestImages;
import com.levi9.reddit.post.exception.CommunityServiceUnavailableException;
import com.levi9.reddit.post.exception.CommunityUnavailableException;
import com.levi9.reddit.post.exception.NotCommunityMemberException;
import com.levi9.reddit.post.exception.NotPostAuthorException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.exception.PostRemovalForbiddenException;
import com.levi9.reddit.post.exception.TooManyImagesException;
import com.levi9.reddit.post.exception.UnsupportedImageTypeException;
import com.levi9.reddit.post.notification.NotificationEventPublisher;
import com.levi9.reddit.post.notification.NotificationEventType;
import com.levi9.reddit.post.notification.NotificationPayload;
import com.levi9.reddit.post.repository.CommunityPostBarrierRepository;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.storage.ImageStorage;
import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class PostCommandServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-19T12:00:00Z");
    private static final long COMMUNITY = 7L;
    private static final long POST_ID = 3L;

    private static final Actor AUTHOR = new Actor(5, "marko", false);
    private static final Actor STRANGER = new Actor(6, "ana", false);
    private static final Actor ADMIN = new Actor(8, "boss", true);

    private final PostRepository posts = mock(PostRepository.class);
    private final CommunityPostBarrierRepository barriers = mock(CommunityPostBarrierRepository.class);
    private final CommunityDirectory communities = mock(CommunityDirectory.class);
    private final ImageStorage imageStorage = mock(ImageStorage.class);
    private final NotificationEventPublisher notifications = mock(NotificationEventPublisher.class);
    private final PostCommandService service = new PostCommandService(
            posts, communities, new NewPostWriter(posts, barriers, imageStorage), new ImageSanitizer(),
            Clock.fixed(NOW, ZoneOffset.UTC), notifications);

    @BeforeEach
    void openBarrier() {
        when(barriers.findById(COMMUNITY)).thenReturn(Optional.of(new CommunityPostBarrier(COMMUNITY)));
    }

    @Nested
    class Create {
        private final CreatePostDTO request = new CreatePostDTO("Hello", "Body", COMMUNITY);

        @BeforeEach
        void memberOfActiveCommunity() {
            when(communities.findActiveName(COMMUNITY)).thenReturn(Optional.of("java"));
            when(communities.isMember(COMMUNITY, AUTHOR.id())).thenReturn(true);
            when(posts.save(any(Post.class))).thenAnswer(call -> call.getArgument(0));
        }

        @Test
        void savesPostWithCallerAsAuthor() {
            PostDTO response = service.create(request, List.of(), AUTHOR);

            ArgumentCaptor<Post> saved = ArgumentCaptor.forClass(Post.class);
            verify(posts).save(saved.capture());
            Post post = saved.getValue();
            assertThat(post.getTitle()).isEqualTo("Hello");
            assertThat(post.getContent()).isEqualTo("Body");
            assertThat(post.getCommunityId()).isEqualTo(COMMUNITY);
            assertThat(post.getCommunityName()).as("copied from community-service").isEqualTo("java");
            assertThat(post.getAuthorId()).isEqualTo(AUTHOR.id());
            assertThat(post.getAuthorUsername()).isEqualTo("marko");
            assertThat(post.getUpdatedAt()).as("a new post is not edited").isNull();
            assertThat(post.isRemoved()).isFalse();

            assertThat(response.title()).isEqualTo("Hello");
            assertThat(response.authorUsername()).isEqualTo("marko");
            assertThat(response.communityName()).isEqualTo("java");
            assertThat(response.score()).isZero();
            assertThat(response.commentCount()).isZero();
        }

        @Test
        void withoutContent_isAllowed() {
            PostDTO response = service.create(new CreatePostDTO("Only a title", null, COMMUNITY), List.of(), AUTHOR);

            assertThat(response.content()).isNull();
        }

        @Test
        void inactiveCommunity_isUnprocessableAndSavesNothing() {
            when(communities.findActiveName(COMMUNITY)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.create(request, List.of(), AUTHOR))
                    .isInstanceOf(CommunityUnavailableException.class);
            verify(posts, never()).save(any());
        }

        @Test
        void closedBarrier_isUnprocessableAndSavesNothing() {
            CommunityPostBarrier closed = new CommunityPostBarrier(COMMUNITY);
            closed.close(1L, Instant.parse("2026-11-30T10:00:00Z"));
            when(barriers.findById(COMMUNITY)).thenReturn(Optional.of(closed));

            assertThatThrownBy(() -> service.create(request, List.of(), AUTHOR))
                    .isInstanceOf(CommunityUnavailableException.class);
            verify(posts, never()).save(any());
            verifyNoInteractions(imageStorage);
        }

        @Test
        void nonMember_isForbiddenAndSavesNothing() {
            assertThatThrownBy(() -> service.create(request, List.of(), STRANGER))
                    .isInstanceOf(NotCommunityMemberException.class);
            verify(posts, never()).save(any());
        }
    }

    @Nested
    class CreateWithImages {
        // Real files: images are decoded and re-encoded, so storage receives new bytes (matched by content type)
        private static final byte[] PNG = TestImages.png(4, 3);
        private static final byte[] JPEG = TestImages.jpeg(4, 3);
        private static final byte[] TEXT = "not an image".getBytes(StandardCharsets.US_ASCII);
        /** Passes the cheap format check, but there is no image behind the PNG signature. */
        private static final byte[] ONLY_MAGIC_BYTES = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1, 2, 3};

        private final CreatePostDTO request = new CreatePostDTO("Hello", null, COMMUNITY);

        @BeforeEach
        void memberOfActiveCommunityInsideATransaction() {
            when(communities.findActiveName(COMMUNITY)).thenReturn(Optional.of("java"));
            when(communities.isMember(COMMUNITY, AUTHOR.id())).thenReturn(true);
            when(posts.save(any(Post.class))).thenAnswer(call -> call.getArgument(0));
            // What @Transactional provides at runtime: a place to register the rollback clean-up.
            TransactionSynchronizationManager.initSynchronization();
        }

        @AfterEach
        void endTransaction() {
            TransactionSynchronizationManager.clearSynchronization();
        }

        @Test
        void storesEachImageWithDetectedTypeAndLinksKeysToThePost() {
            service.create(request, List.of(PNG, JPEG), AUTHOR);

            ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
            verify(imageStorage, times(2)).store(keys.capture(), any(), eq("image/png"));
            verify(imageStorage, times(2)).store(keys.capture(), any(), eq("image/jpeg"));
            assertThat(keys.getAllValues().get(0)).matches("posts/[0-9a-f-]{36}\\.png");
            assertThat(keys.getAllValues().get(1)).isEqualTo(keys.getAllValues().get(0) + ".preview");
            assertThat(keys.getAllValues().get(2)).matches("posts/[0-9a-f-]{36}\\.jpg");
            assertThat(keys.getAllValues().get(3)).isEqualTo(keys.getAllValues().get(2) + ".preview");

            ArgumentCaptor<Post> saved = ArgumentCaptor.forClass(Post.class);
            verify(posts).save(saved.capture());
            assertThat(saved.getValue().getImages()).extracting(image -> image.getS3Key())
                    .containsExactly(keys.getAllValues().get(0), keys.getAllValues().get(2));
        }

        @Test
        void committedTransaction_keepsTheFiles() {
            service.create(request, List.of(PNG), AUTHOR);

            complete(TransactionSynchronization.STATUS_COMMITTED);

            verify(imageStorage, never()).delete(any());
        }

        @Test
        void rolledBackTransaction_deletesTheUploadedFiles() {
            service.create(request, List.of(PNG, JPEG), AUTHOR);
            ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
            verify(imageStorage, times(4)).store(keys.capture(), any(), any());

            complete(TransactionSynchronization.STATUS_ROLLED_BACK);

            keys.getAllValues().forEach(key -> verify(imageStorage).delete(key));
        }

        @Test
        void failedUploadHalfway_deletesWhatWasAlreadyStored() {
            doThrow(new IllegalStateException("S3 down")).when(imageStorage).store(any(), any(), eq("image/jpeg"));

            assertThatThrownBy(() -> service.create(request, List.of(PNG, JPEG), AUTHOR))
                    .isInstanceOf(IllegalStateException.class);
            verify(posts, never()).save(any());
            ArgumentCaptor<String> firstKey = ArgumentCaptor.forClass(String.class);
            verify(imageStorage, times(2)).store(firstKey.capture(), any(), eq("image/png"));

            complete(TransactionSynchronization.STATUS_ROLLED_BACK);

            firstKey.getAllValues().forEach(key -> verify(imageStorage).delete(key));
        }

        @Test
        void failedCleanup_isSwallowed() {
            service.create(request, List.of(PNG), AUTHOR);
            doThrow(new IllegalStateException("S3 down")).when(imageStorage).delete(any());

            complete(TransactionSynchronization.STATUS_ROLLED_BACK); // must not throw
        }

        @Test
        void invalidImage_isRejectedBeforeAnythingHappens() {
            assertThatThrownBy(() -> service.create(request, List.of(PNG, TEXT), AUTHOR))
                    .isInstanceOf(UnsupportedImageTypeException.class);

            verifyNoInteractions(imageStorage, communities);
            verify(posts, never()).save(any());
        }

        @Test
        void tooManyImages_isRejectedBeforeAnythingHappens() {
            assertThatThrownBy(() -> service.create(request, List.of(PNG, PNG, PNG, PNG), AUTHOR))
                    .isInstanceOf(TooManyImagesException.class);

            verifyNoInteractions(imageStorage);
        }

        @Test
        void nonMember_uploadsNothing() {
            assertThatThrownBy(() -> service.create(request, List.of(PNG), STRANGER))
                    .isInstanceOf(NotCommunityMemberException.class);

            verifyNoInteractions(imageStorage);
        }

        /**
         * Decoding is expensive, so it waits for the membership check: a file that passes the cheap checks but
         * can't be decoded gets the outsider a 403, not a 422 that would show it was decoded.
         */
        @Test
        void nonMember_isForbiddenBeforeAnyImageIsDecoded() {
            assertThatThrownBy(() -> service.create(request, List.of(ONLY_MAGIC_BYTES), STRANGER))
                    .isInstanceOf(NotCommunityMemberException.class);

            verifyNoInteractions(imageStorage);
        }

        @Test
        void memberWithUndecodableImage_isRejectedAndUploadsNothing() {
            assertThatThrownBy(() -> service.create(request, List.of(PNG, ONLY_MAGIC_BYTES), AUTHOR))
                    .isInstanceOf(UnsupportedImageTypeException.class)
                    .hasMessageContaining("Image 2");

            verifyNoInteractions(imageStorage);
            verify(posts, never()).save(any());
        }

        @Test
        void unavailableCommunity_uploadsNothing() {
            when(communities.findActiveName(COMMUNITY)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.create(request, List.of(PNG), AUTHOR))
                    .isInstanceOf(CommunityUnavailableException.class);

            verifyNoInteractions(imageStorage);
        }

        /** Fail closed: when community-service can't answer, the post is refused, not accepted unchecked. */
        @Test
        void communityServiceDown_uploadsAndSavesNothing() {
            when(communities.findActiveName(COMMUNITY))
                    .thenThrow(new CommunityServiceUnavailableException(new ConnectException("refused")));

            assertThatThrownBy(() -> service.create(request, List.of(PNG), AUTHOR))
                    .isInstanceOf(CommunityServiceUnavailableException.class);

            verifyNoInteractions(imageStorage);
            verify(posts, never()).save(any());
        }

        private void complete(int status) {
            TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCompletion(status));
        }
    }

    @Nested
    class Edit {
        private final EditPostDTO request = new EditPostDTO("New title", "New body");
        private final Post post = new Post("Old title", "Old body", AUTHOR.id(), AUTHOR.username(), COMMUNITY, "java");

        @BeforeEach
        void postExists() {
            when(posts.findByIdForUpdate(POST_ID)).thenReturn(Optional.of(post));
        }

        @Test
        void author_changesTitleContentAndUpdatedAt() {
            PostDTO response = service.edit(POST_ID, request, AUTHOR);

            assertThat(post.getTitle()).isEqualTo("New title");
            assertThat(post.getContent()).isEqualTo("New body");
            assertThat(response.title()).isEqualTo("New title");
            assertThat(response.updatedAt()).isEqualTo(NOW);
        }

        @Test
        void stranger_isForbidden() {
            assertThatThrownBy(() -> service.edit(POST_ID, request, STRANGER))
                    .isInstanceOf(NotPostAuthorException.class);
            assertThat(post.getTitle()).isEqualTo("Old title");
        }

        @Test
        void admin_isForbidden() {
            assertThatThrownBy(() -> service.edit(POST_ID, request, ADMIN))
                    .isInstanceOf(NotPostAuthorException.class);
        }

        @Test
        void removedPost_isNotFound() {
            post.remove(AUTHOR.id(), NOW.minusSeconds(60));

            assertThatThrownBy(() -> service.edit(POST_ID, request, AUTHOR))
                    .isInstanceOf(PostNotFoundException.class);
        }

        @Test
        void missingPost_isNotFound() {
            assertThatThrownBy(() -> service.edit(99L, request, AUTHOR))
                    .isInstanceOf(PostNotFoundException.class)
                    .hasMessageContaining("99");
        }
    }

    @Nested
    class Delete {
        private final Post post = new Post("Title", "Body", AUTHOR.id(), AUTHOR.username(), COMMUNITY, "java");

        @BeforeEach
        void postExists() {
            ReflectionTestUtils.setField(post, "id", POST_ID);
            when(posts.findByIdForUpdate(POST_ID)).thenReturn(Optional.of(post));
        }

        @Test
        void author_softRemoves() {
            service.delete(POST_ID, AUTHOR);

            assertThat(post.isRemoved()).isTrue();
            assertThat(post.getRemovedAt()).isEqualTo(NOW);
            assertThat(post.getRemovedBy()).isEqualTo(AUTHOR.id());
            verify(posts, never()).delete(any());
            verifyNoInteractions(notifications);
        }

        @Test
        void admin_softRemoves() {
            service.delete(POST_ID, ADMIN);

            assertThat(post.getRemovedBy()).isEqualTo(ADMIN.id());
            verify(notifications).publishAfterCommit(NotificationEventType.POST_REMOVED,
                    new NotificationPayload.PostRemoved(POST_ID, AUTHOR.id(), "Title", ADMIN.id()));
        }

        @Test
        void twice_succeedsAndKeepsFirstRemoval() {
            service.delete(POST_ID, AUTHOR);
            service.delete(POST_ID, ADMIN);

            assertThat(post.getRemovedBy()).isEqualTo(AUTHOR.id());
            verifyNoInteractions(notifications);
        }

        @Test
        void repeatedAdminRemovalPublishesOnlyOnce() {
            service.delete(POST_ID, ADMIN);
            service.delete(POST_ID, ADMIN);

            verify(notifications, times(1)).publishAfterCommit(NotificationEventType.POST_REMOVED,
                    new NotificationPayload.PostRemoved(POST_ID, AUTHOR.id(), "Title", ADMIN.id()));
        }

        @Test
        void stranger_isForbidden() {
            assertThatThrownBy(() -> service.delete(POST_ID, STRANGER))
                    .isInstanceOf(PostRemovalForbiddenException.class);
            assertThat(post.isRemoved()).isFalse();
            verifyNoInteractions(notifications);
        }

        @Test
        void missingPost_isNotFound() {
            assertThatThrownBy(() -> service.delete(99L, AUTHOR)).isInstanceOf(PostNotFoundException.class);
        }
    }
}
