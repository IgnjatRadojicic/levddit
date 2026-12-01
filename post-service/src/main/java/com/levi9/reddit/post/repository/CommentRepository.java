package com.levi9.reddit.post.repository;

import com.levi9.reddit.post.entity.Comment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    Page<Comment> findByPostIdAndRemovedAtIsNull(Long postId, Pageable pageable);

    @Query("select c.postId from Comment c where c.id = :id")
    Optional<Long> findPostIdById(@Param("id") Long id);

    // Comment half of karma: removed comments stop counting. 0 when the user has no comments.
    // lower() matches the ix_comments_author_username index (V7).
    @Query("""
            select coalesce(sum(c.score), 0) from Comment c
            where lower(c.authorUsername) = lower(:username) and c.removedAt is null
            """)
    long sumVisibleScoreByAuthorUsername(@Param("username") String username);
}
