package com.levi9.reddit.post.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One row per community that ever received a post. While {@code closedAt} is null, creation is open; shutdown sets
 * it permanently. Both paths lock this row in their write transaction, which is what makes the barrier durable.
 */
@Entity
@Table(name = "community_post_barriers")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CommunityPostBarrier {

    @Id
    @Column(name = "community_id")
    private Long communityId;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "closed_by")
    private Long closedBy;

    public CommunityPostBarrier(long communityId) {
        this.communityId = communityId;
    }

    public boolean isClosed() {
        return closedAt != null;
    }

    public void close(long actorId, Instant at) {
        this.closedBy = Objects.requireNonNull(actorId, "actorId");
        this.closedAt = Objects.requireNonNull(at, "at");
    }
}
