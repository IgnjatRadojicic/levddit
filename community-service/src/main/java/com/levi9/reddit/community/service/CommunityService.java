package com.levi9.reddit.community.service;

import com.levi9.reddit.community.client.PostServiceClient;
import com.levi9.reddit.community.dto.CommunityDTO;
import com.levi9.reddit.community.dto.AdminCommunityDTO;
import com.levi9.reddit.community.dto.CommunityDetailDTO;
import com.levi9.reddit.community.dto.CommunitySort;
import com.levi9.reddit.community.dto.InternalCommunityDTO;
import com.levi9.reddit.community.dto.PageDTO;
import com.levi9.reddit.community.entity.Community;
import com.levi9.reddit.community.entity.CommunityMemberId;
import com.levi9.reddit.community.exception.CommunityNotFoundException;
import com.levi9.reddit.community.exception.ConflictException;
import com.levi9.reddit.community.exception.ErrorType;
import com.levi9.reddit.community.repository.CommunityMemberRepository;
import com.levi9.reddit.community.repository.CommunityRepository;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CommunityService {
    // A second key breaks ties, so two rows with the same value never swap places between pages.
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    private static final Sort MOST_MEMBERS_FIRST = Sort.by(Sort.Order.desc("memberCount"), Sort.Order.desc("id"));

    private final CommunityRepository communities;
    private final CommunityMemberRepository members;
    private final PostServiceClient postServiceClient;

    /**
     * Active communities only.
     *
     * @param sort ordering, see {@link CommunitySort}
     * @param name only communities whose name contains this text, or {@code null}/blank for all
     */
    @Transactional(readOnly = true)
    public PageDTO<CommunityDTO> findCommunities(CommunitySort sort, String name, int page, int size, Long viewerId) {
        Pageable pageable = PageRequest.of(page, size, sortOf(sort));
        String filter = name == null || name.isBlank() ? null : name.strip();

        Page<Community> result = filter == null
                ? communities.findByActiveTrue(pageable)
                : communities.findByActiveTrueAndNameContainingIgnoreCase(filter, pageable);

        Set<Long> joined = joinedAmong(result.getContent(), viewerId);
        return toPage(result, community -> new CommunityDTO(
                community.getName(), community.getMemberCount(), joined.contains(community.getId())));
    }

    /** A visitor without a session has joined nothing, so no query is sent for them or for an empty page. */
    private Set<Long> joinedAmong(List<Community> page, Long viewerId) {
        if (viewerId == null || page.isEmpty()) {
            return Collections.emptySet();
        }
        return members.findJoinedCommunityIds(viewerId, page.stream().map(Community::getId).toList());
    }

    /** ADMIN list of shut-down communities, same shape and sorting options as the public active list. */
    @Transactional(readOnly = true)
    public PageDTO<CommunityDTO> findInactiveCommunities(CommunitySort sort, String name, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, sortOf(sort));
        String filter = name == null || name.isBlank() ? null : name.strip();

        Page<Community> result = filter == null
                ? communities.findByActiveFalse(pageable)
                : communities.findByActiveFalseAndNameContainingIgnoreCase(filter, pageable);

        return toPage(result, community -> new CommunityDTO(community.getName(), community.getMemberCount(), false));
    }

    /** Null active means no status restriction. Sorting and pagination apply to the combined result. */
    @Transactional(readOnly = true)
    public PageDTO<AdminCommunityDTO> findAdminCommunities(Boolean active, CommunitySort sort, String name, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, sortOf(sort));
        String filter = name == null || name.isBlank() ? null : name.strip();
        Page<Community> result;
        if (active == null) {
            result = filter == null ? communities.findAll(pageable)
                    : communities.findByNameContainingIgnoreCase(filter, pageable);
        } else if (active) {
            result = filter == null ? communities.findByActiveTrue(pageable)
                    : communities.findByActiveTrueAndNameContainingIgnoreCase(filter, pageable);
        } else {
            result = filter == null ? communities.findByActiveFalse(pageable)
                    : communities.findByActiveFalseAndNameContainingIgnoreCase(filter, pageable);
        }
        return toPage(result, c -> new AdminCommunityDTO(c.getName(), c.getMemberCount(), c.isActive()));
    }

    private static Sort sortOf(CommunitySort sort) {
        return switch (sort) {
            case NEW -> NEWEST_FIRST;
            case TOP -> MOST_MEMBERS_FIRST;
        };
    }

    /** {@code viewerId} is null for a visitor without a session; their {@code joined} is false. */
    @Transactional(readOnly = true)
    public CommunityDetailDTO getCommunity(String name, Long viewerId) {
        Community community = communities.findActiveByName(name)
                .orElseThrow(() -> new CommunityNotFoundException(name));
        boolean joined = viewerId != null
                && members.existsById(new CommunityMemberId(community.getId(), viewerId));
        return detail(community, joined);
    }

    /** Internal lookup by id: a missing or inactive community is a 404 to the caller. */
    @Transactional(readOnly = true)
    public InternalCommunityDTO getActiveById(long id) {
        Community community = communities.findById(id)
                .filter(Community::isActive)
                .orElseThrow(() -> new CommunityNotFoundException(id));
        return new InternalCommunityDTO(community.getName(), community.isActive());
    }

    @Transactional
    public CommunityDetailDTO create(String name, String description, long creatorId) {
        if (communities.findByName(name).isPresent()) {
            throw new ConflictException(ErrorType.COMMUNITY_NAME_TAKEN, "Community name is already taken: " + name);
        }
        Community community = new Community(name, creatorId);
        community.updateDescription(description);
        try {
            Community saved = communities.save(community);
            communities.flush(); // surface a concurrent duplicate here, where we can map it to 409
            return detail(saved, false); // creating a community does not join the creator to it
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(ErrorType.COMMUNITY_NAME_TAKEN, "Community name is already taken: " + name);
        }
    }

    @Transactional
    public void updateDescription(String name, String description) {
        findForAdmin(name).updateDescription(description);
    }

    /**
     * Permanent, logical deletion. Posts live in post-service's database, so they are soft-removed there first;
     * if that call fails nothing is shut down. There is deliberately no way back.
     */
    @Transactional
    public void deactivate(String name, long adminId) {
        Community community = findForAdmin(name);
        postServiceClient.removePosts(community.getId(), adminId);
        community.deactivate();
    }

    private Community findForAdmin(String name) {
        return communities.findByName(name)
                .orElseThrow(() -> new CommunityNotFoundException(name));
    }

    private static CommunityDetailDTO detail(Community community, boolean joined) {
        return new CommunityDetailDTO(
                community.getId(),
                community.getName(),
                community.getDescription(),
                community.getCreatorId(),
                community.getMemberCount(),
                community.getCreatedAt(),
                joined);
    }

    static <E, R> PageDTO<R> toPage(Page<E> page, Function<E, R> mapper) {
        return new PageDTO<>(
                page.getContent().stream().map(mapper).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }
}
