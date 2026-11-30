package com.levi9.reddit.post;

import static org.assertj.core.api.Assertions.assertThat;

import com.levi9.reddit.post.dto.CommentDTO;
import com.levi9.reddit.post.dto.CreateCommentDTO;
import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.repository.CommentRepository;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.service.CommentCommandService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class CommentConcurrencyIntegrationTests {
    @Autowired PostRepository posts;
    @Autowired CommentRepository commentRepository;
    @Autowired CommentCommandService comments;

    @Test
    void concurrentCreatesAndRepeatedDeletesKeepCountAccurate() throws Exception {
        long postId = posts.save(new Post("Title", 7L, "writer", 100L, "java")).getId();
        Actor actor = new Actor(42L, "marko", false);
        try (var executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            var first = executor.submit(() -> {
                start.await();
                return comments.create(postId, new CreateCommentDTO("First"), actor);
            });
            var second = executor.submit(() -> {
                start.await();
                return comments.create(postId, new CreateCommentDTO("Second"), actor);
            });
            start.countDown();
            CommentDTO created = first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
            assertThat(posts.findById(postId).orElseThrow().getCommentCount()).isEqualTo(2);

            CountDownLatch deleteStart = new CountDownLatch(1);
            var deleteOne = executor.submit(() -> {
                deleteStart.await();
                comments.delete(created.id(), actor);
                return null;
            });
            var deleteAgain = executor.submit(() -> {
                deleteStart.await();
                comments.delete(created.id(), actor);
                return null;
            });
            deleteStart.countDown();
            deleteOne.get(10, TimeUnit.SECONDS);
            deleteAgain.get(10, TimeUnit.SECONDS);
            assertThat(posts.findById(postId).orElseThrow().getCommentCount()).isEqualTo(1);
        } finally {
            // This test needs committed rows for multiple transactions, so clean up explicitly.
            commentRepository.deleteAll(commentRepository.findAll().stream()
                    .filter(comment -> comment.getPostId() == postId).toList());
            posts.deleteById(postId);
        }
    }
}
