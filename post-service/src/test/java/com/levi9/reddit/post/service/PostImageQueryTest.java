package com.levi9.reddit.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.levi9.reddit.post.client.CommunityDirectory;
import com.levi9.reddit.post.dto.PostDTO;
import com.levi9.reddit.post.dto.PostImageDTO;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.entity.PostImage;
import com.levi9.reddit.post.exception.ImageNotFoundException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.repository.CommentRepository;
import com.levi9.reddit.post.repository.CommentVoteRepository;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.repository.PostVoteRepository;
import com.levi9.reddit.post.storage.ImageStorage.StoredImage;
import com.levi9.reddit.post.storage.ImageStorage;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

/** Images in post responses and serving one image file. */
class PostImageQueryTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private final PostRepository posts = mock(PostRepository.class);
    private final ImageStorage imageStorage = mock(ImageStorage.class);
    private final PostQueryService service =
            new PostQueryService(mock(CommunityDirectory.class), posts, mock(PostVoteRepository.class),
                    mock(CommentRepository.class), mock(CommentVoteRepository.class), imageStorage, Clock.systemUTC(),
                    mock(PlatformTransactionManager.class));

    private final Post post = withId(new Post("Hello", 1L, "luka", 7L, "java"), 3L);
    private final PostImage first = withId(post.addImage("posts/a.png"), 10L);
    private final PostImage second = withId(post.addImage("posts/b.jpg"), 11L);

    @Test
    void postResponse_listsImagesInOrderWithTheirUrls() {
        PostDTO response = PostMapper.toResponse(post);

        assertThat(response.images()).containsExactly(
                new PostImageDTO(10L, "/api/posts/3/images/10", "/api/posts/3/images/10/preview"),
                new PostImageDTO(11L, "/api/posts/3/images/11", "/api/posts/3/images/11/preview"));
    }

    @Test
    void postResponse_withoutImages_hasEmptyList() {
        PostDTO response = PostMapper.toResponse(withId(new Post("Plain", 1L, "luka", 7L, "java"), 4L));

        assertThat(response.images()).isEmpty();
    }

    @Test
    void getImage_returnsTheFileOfThatImage() {
        when(posts.findByIdAndRemovedAtIsNull(3L)).thenReturn(Optional.of(post));
        StoredImage file = new StoredImage(PNG, "image/png");
        when(imageStorage.load("posts/b.jpg")).thenReturn(Optional.of(file));

        assertThat(service.getImage(3L, 11L)).isSameAs(file);
        verify(imageStorage).load("posts/b.jpg");
    }

    @Test
    void getImage_ofMissingOrRemovedPost_isPostNotFound() {
        when(posts.findByIdAndRemovedAtIsNull(3L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getImage(3L, 10L)).isInstanceOf(PostNotFoundException.class);
        verifyNoInteractions(imageStorage);
    }

    @Test
    void getImage_thatBelongsToAnotherPost_isImageNotFound() {
        when(posts.findByIdAndRemovedAtIsNull(3L)).thenReturn(Optional.of(post));

        assertThatThrownBy(() -> service.getImage(3L, 99L))
                .isInstanceOf(ImageNotFoundException.class)
                .hasMessage("Post 3 has no image 99");
        verifyNoInteractions(imageStorage);
    }

    @Test
    void getImage_whoseFileIsMissingFromStorage_isImageNotFound() {
        when(posts.findByIdAndRemovedAtIsNull(3L)).thenReturn(Optional.of(post));
        when(imageStorage.load(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getImage(3L, 10L)).isInstanceOf(ImageNotFoundException.class);
    }

    @Test
    void preview_servesPreviewWhenPresentAndFallsBackOnlyWhenMissing() {
        when(posts.findByIdAndRemovedAtIsNull(3L)).thenReturn(Optional.of(post));
        StoredImage original = new StoredImage(PNG, "image/png");
        StoredImage preview = new StoredImage(new byte[]{1}, "image/png");
        when(imageStorage.load("posts/a.png.preview")).thenReturn(Optional.of(preview), Optional.empty());
        when(imageStorage.load("posts/a.png")).thenReturn(Optional.of(original));

        assertThat(service.getImagePreview(3L, 10L)).isSameAs(preview);
        assertThat(service.getImagePreview(3L, 10L)).isSameAs(original);
    }

    @Test
    void preview_doesNotHideStorageFailures() {
        when(posts.findByIdAndRemovedAtIsNull(3L)).thenReturn(Optional.of(post));
        when(imageStorage.load("posts/a.png.preview")).thenThrow(new IllegalStateException("S3 unavailable"));
        assertThatThrownBy(() -> service.getImagePreview(3L, 10L))
                .isInstanceOf(IllegalStateException.class).hasMessage("S3 unavailable");
        verify(imageStorage, org.mockito.Mockito.never()).load("posts/a.png");
    }

    @Test
    void preview_checksVisibilityAndOwnershipBeforeStorage() {
        when(posts.findByIdAndRemovedAtIsNull(3L)).thenReturn(Optional.empty(), Optional.of(post));
        assertThatThrownBy(() -> service.getImagePreview(3L, 10L)).isInstanceOf(PostNotFoundException.class);
        assertThatThrownBy(() -> service.getImagePreview(3L, 99L)).isInstanceOf(ImageNotFoundException.class);
        verifyNoInteractions(imageStorage);
    }

    private static <T> T withId(T entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }
}
