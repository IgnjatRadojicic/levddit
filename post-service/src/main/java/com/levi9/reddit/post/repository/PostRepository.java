package com.levi9.reddit.post.repository;

import com.levi9.reddit.post.entity.Post;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostRepository extends JpaRepository<Post, Long> {
    String SITEMAP_ELIGIBILITY = "p.removedAt is null";

    @Query("select p.id from Post p where " + SITEMAP_ELIGIBILITY + " order by p.id asc")
    Page<Long> findSitemapIds(Pageable pageable);

    @Query("select count(p) from Post p where " + SITEMAP_ELIGIBILITY)
    long countSitemapEligible();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Post p where p.id = :id")
    Optional<Post> findByIdForUpdate(@Param("id") Long id);

    // "RemovedAtIsNull" everywhere: removed posts stay in the database but never show up in reads.

    Optional<Post> findByIdAndRemovedAtIsNull(Long id);

    boolean existsByIdAndRemovedAtIsNull(Long id);

    Page<Post> findByRemovedAtIsNull(Pageable pageable);

    Page<Post> findByCommunityIdAndRemovedAtIsNull(Long communityId, Pageable pageable);

    Page<Post> findByAuthorIdAndRemovedAtIsNull(Long authorId, Pageable pageable);

    // Usernames are unique ignoring case (as in auth-service), so u/Ana and u/ana are one author.
    // lower() matches the ix_posts_author_username index.
    @Query("select p from Post p where lower(p.authorUsername) = lower(:username) and p.removedAt is null")
    Page<Post> findVisibleByAuthorUsername(@Param("username") String username, Pageable pageable);

    // Post half of karma: removed posts stop counting. 0 when the user has no posts.
    @Query("""
            select coalesce(sum(p.score), 0) from Post p
            where lower(p.authorUsername) = lower(:username) and p.removedAt is null
            """)
    long sumVisibleScoreByAuthorUsername(@Param("username") String username);

    // Spring Data escapes % and _ in the search text, so they match literally instead of as wildcards.
    Page<Post> findByTitleContainingIgnoreCaseAndRemovedAtIsNull(String title, Pageable pageable);

    Page<Post> findByCommunityIdAndTitleContainingIgnoreCaseAndRemovedAtIsNull(
            Long communityId, String title, Pageable pageable);

    // Highest score first; on a tie the newer post (larger id) wins, so the order is always the same.
    List<Post> findTop10ByRemovedAtIsNullOrderByScoreDescIdDesc();

    // Same ranking, limited to posts created at or after `since`.
    List<Post> findTop10ByCreatedAtGreaterThanEqualAndRemovedAtIsNullOrderByScoreDescIdDesc(Instant since);

    // The following feed: posts from all of the caller's joined communities. The Pageable carries the ordering.
    Page<Post> findByCommunityIdInAndRemovedAtIsNull(Collection<Long> communityIds, Pageable pageable);

    /**
     * Bulk soft removal when community-service shuts a community down. Both columns are written together so the
     * {@code ck_posts_removed} constraint stays true, and rows already removed keep their original removal.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Post p set p.removedAt = :at, p.removedBy = :actorId
            where p.communityId = :communityId and p.removedAt is null
            """)
    int removeAllInCommunity(@Param("communityId") long communityId,
                             @Param("at") Instant at,
                             @Param("actorId") long actorId);
}
