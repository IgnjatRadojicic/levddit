package com.levi9.reddit.community.repository;

import com.levi9.reddit.community.entity.Community;
import com.levi9.reddit.community.entity.CommunityMember;
import com.levi9.reddit.community.entity.CommunityMemberId;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CommunityMemberRepository extends JpaRepository<CommunityMember, CommunityMemberId> {

    /**
     * The caller's joined communities, most recently joined first. Shut-down communities are skipped:
     * their membership rows stay in the database, but no public read shows them. The name breaks ties,
     * so two rows with the same join time never swap places between pages.
     */
    @Query("""
            select c from CommunityMember m
            join Community c on c.id = m.id.communityId
            where m.id.userId = :userId and c.active = true
            order by m.joinedAt desc, c.name asc
            """)
    Page<Community> findJoinedCommunities(@Param("userId") long userId, Pageable pageable);

    /** Which of these communities the user has joined: one query for a whole page instead of one per row. */
    @Query("""
            select m.id.communityId from CommunityMember m
            where m.id.userId = :userId and m.id.communityId in :communityIds
            """)
    Set<Long> findJoinedCommunityIds(@Param("userId") long userId,
                                     @Param("communityIds") Collection<Long> communityIds);

    /** Ids of all the user's active joined communities, for post-service's following feed. */
    @Query("""
            select m.id.communityId from CommunityMember m
            join Community c on c.id = m.id.communityId
            where m.id.userId = :userId and c.active = true
            """)
    List<Long> findAllJoinedCommunityIds(@Param("userId") long userId);
}
