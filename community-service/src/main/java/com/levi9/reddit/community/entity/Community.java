package com.levi9.reddit.community.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "communities")
@Getter
public class Community {
    /** Plain name only; the {@code r/} prefix is a frontend display concern. */
    public static final String NAME_PATTERN = "[A-Za-z0-9_-]{1,50}";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(columnDefinition = "text")
    private String description;

    @Column(name = "creator_id", nullable = false, updatable = false)
    private Long creatorId;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "member_count", nullable = false)
    private int memberCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Community() {}

    public Community(String name, Long creatorId) {
        this.name = Objects.requireNonNull(name, "name");
        this.creatorId = Objects.requireNonNull(creatorId, "creatorId");
    }

    public void updateDescription(String description) {
        this.description = description;
    }

    /** Permanent, logical deletion: the row stays, but the community never becomes active again. */
    public void deactivate() {
        this.active = false;
    }

    public void updateMemberCount(int count) {
        if (count < 0) {
            throw new IllegalArgumentException("Member count cannot be negative");
        }
        this.memberCount = count;
    }
}
