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
}
