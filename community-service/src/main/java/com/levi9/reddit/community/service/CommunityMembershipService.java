package com.levi9.reddit.community.service;

import static com.levi9.reddit.community.service.CommunityService.toPage;

import com.levi9.reddit.community.dto.CommunityDTO;
import com.levi9.reddit.community.dto.InternalJoinedCommunitiesDTO;
import com.levi9.reddit.community.dto.PageDTO;
import com.levi9.reddit.community.entity.Community;
import com.levi9.reddit.community.entity.CommunityMember;
import com.levi9.reddit.community.entity.CommunityMemberId;
import com.levi9.reddit.community.exception.CommunityNotFoundException;
import com.levi9.reddit.community.repository.CommunityMemberRepository;
import com.levi9.reddit.community.repository.CommunityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Membership changes and the stored member count are always written in the same transaction. */
@Service
@RequiredArgsConstructor
public class CommunityMembershipService {
    private final CommunityRepository communities;
    private final CommunityMemberRepository members;

    /** Joining twice is harmless: the second call changes nothing. */
    @Transactional
    public void join(String name, long userId) {
        Community community = communities.findActiveByNameForUpdate(name)
                .orElseThrow(() -> new CommunityNotFoundException(name));
        CommunityMemberId memberId = new CommunityMemberId(community.getId(), userId);
        if (members.existsById(memberId)) {
            return;
        }
        members.save(new CommunityMember(memberId));
        community.updateMemberCount(community.getMemberCount() + 1);
    }

    /**
     * Leaving when not a member is harmless: the call changes nothing. Inactive communities are included,
     * otherwise a member of a shut-down community could never remove the membership.
     */
    @Transactional
    public void leave(String name, long userId) {
        Community community = communities.findByNameForUpdate(name)
                .orElseThrow(() -> new CommunityNotFoundException(name));
        CommunityMemberId memberId = new CommunityMemberId(community.getId(), userId);
        if (!members.existsById(memberId)) {
            return;
        }
        members.deleteById(memberId);
        community.updateMemberCount(community.getMemberCount() - 1);
    }

    /** The communities the caller has joined, pageable and most recently joined first. */
    @Transactional(readOnly = true)
    public PageDTO<CommunityDTO> findMyCommunities(long userId, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Community> joined = members.findJoinedCommunities(userId, pageable);
        return toPage(joined, community -> new CommunityDTO(community.getName(), community.getMemberCount(), true));
    }

    /** Ids of the user's active memberships, for post-service's following feed. */
    @Transactional(readOnly = true)
    public InternalJoinedCommunitiesDTO joinedCommunityIds(long userId) {
        return new InternalJoinedCommunitiesDTO(members.findAllJoinedCommunityIds(userId));
    }

    /** The caller's membership by name; a missing or inactive community is a 404. */
    @Transactional(readOnly = true)
    public boolean isMember(String name, long userId) {
        Community community = communities.findActiveByName(name)
                .orElseThrow(() -> new CommunityNotFoundException(name));
        return members.existsById(new CommunityMemberId(community.getId(), userId));
    }

    /** Internal membership check: a missing or inactive community is a 404, a non-member is simply false. */
    @Transactional(readOnly = true)
    public boolean isMember(long communityId, long userId) {
        Community community = communities.findById(communityId)
                .filter(Community::isActive)
                .orElseThrow(() -> new CommunityNotFoundException(communityId));
        return members.existsById(new CommunityMemberId(community.getId(), userId));
    }
}
