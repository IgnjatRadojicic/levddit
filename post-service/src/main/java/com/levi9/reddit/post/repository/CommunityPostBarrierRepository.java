package com.levi9.reddit.post.repository;

import com.levi9.reddit.post.entity.CommunityPostBarrier;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * The durable barrier between post creation and community shutdown. Both writes run against the same row, so the
 * row lock serializes them until the calling transaction commits.
 */
public interface CommunityPostBarrierRepository extends JpaRepository<CommunityPostBarrier, Long> {

    /**
     * No-op upsert: creates the row if this is the community's first post, and takes an exclusive row lock. The
     * caller must read the row afterwards, inside the same transaction, before deciding whether to insert a post.
     */
    @Modifying
    @Query(value = """
            insert into community_post_barriers (community_id) values (:communityId)
            on conflict (community_id) do update set community_id = excluded.community_id
            """, nativeQuery = true)
    void lock(@Param("communityId") long communityId);

    /** Permanently closes creation for the community, taking the same row lock. */
    @Modifying
    @Query(value = """
            insert into community_post_barriers (community_id, closed_at, closed_by)
            values (:communityId, :at, :actorId)
            on conflict (community_id) do update
            set closed_at = excluded.closed_at, closed_by = excluded.closed_by
            """, nativeQuery = true)
    void close(@Param("communityId") long communityId, @Param("at") Instant at, @Param("actorId") long actorId);
}
