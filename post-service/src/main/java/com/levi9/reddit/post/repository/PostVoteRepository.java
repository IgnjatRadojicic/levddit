package com.levi9.reddit.post.repository;

import com.levi9.reddit.post.entity.PostVote;
import com.levi9.reddit.post.entity.PostVoteId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostVoteRepository extends JpaRepository<PostVote, PostVoteId> {

    /** Upvote milestones count likes, not the cached score, which also includes downvotes. */
    @Query("select count(v) from PostVote v where v.id.postId = :postId and v.value = 1")
    long countUpvotes(@Param("postId") long postId);
}
