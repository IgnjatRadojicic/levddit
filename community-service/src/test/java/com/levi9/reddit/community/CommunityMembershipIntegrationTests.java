package com.levi9.reddit.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.levi9.reddit.community.dto.CommunityDTO;
import com.levi9.reddit.community.dto.PageDTO;
import com.levi9.reddit.community.entity.Community;
import com.levi9.reddit.community.entity.CommunityMember;
import com.levi9.reddit.community.entity.CommunityMemberId;
import com.levi9.reddit.community.exception.CommunityNotFoundException;
import com.levi9.reddit.community.repository.CommunityMemberRepository;
import com.levi9.reddit.community.repository.CommunityRepository;
import com.levi9.reddit.community.dto.CommunitySort;
import com.levi9.reddit.community.service.CommunityMembershipService;
import com.levi9.reddit.community.service.CommunityService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Real-database checks for membership. These tests are deliberately NOT transactional: the lock and the
 * committed member_count can only be exercised when each service call commits on its own.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class CommunityMembershipIntegrationTests {

    @Test
    void sitemapListsActiveCommunitiesInIdOrder() {
        assertThat(communityRepository.countSitemapEligible()).isZero();
        communityRepository.save(new Community("first", 1L));
        Community removed = new Community("removed", 1L); removed.deactivate(); communityRepository.save(removed);
        communityRepository.save(new Community("second", 1L));
        communityRepository.save(new Community("third", 1L));
        var first = communityRepository.findSitemapNames(PageRequest.of(0, 2));
        assertThat(first.getContent()).containsExactly("first", "second");
        assertThat(first.getTotalPages()).isEqualTo(2);
        assertThat(communityRepository.countSitemapEligible()).isEqualTo(3);
        assertThat(communityRepository.findSitemapNames(PageRequest.of(1, 2)).getContent()).containsExactly("third");
    }

    @Autowired
    private CommunityRepository communityRepository;

    @Autowired
    private CommunityMemberRepository communityMemberRepository;

    @Autowired
    private CommunityMembershipService membershipService;

    @Autowired
    private CommunityService communityService;

    @AfterEach
    void cleanUp() {
        communityMemberRepository.deleteAll();
        communityRepository.deleteAll();
    }

    @Test
    void joinTwiceThenLeaveKeepsMembershipAndCountInSync() {
        Community community = communityRepository.save(new Community("backend", 1L));

        membershipService.join("backend", 42L);
        membershipService.join("backend", 42L);

        assertThat(communityMemberRepository.existsById(new CommunityMemberId(community.getId(), 42L))).isTrue();
        assertThat(communityRepository.findById(community.getId()).orElseThrow().getMemberCount()).isEqualTo(1);

        membershipService.leave("backend", 42L);

        assertThat(communityMemberRepository.count()).isZero();
        assertThat(communityRepository.findById(community.getId()).orElseThrow().getMemberCount()).isZero();
    }

    @Test
    void leaveWorksForDeactivatedCommunityButJoinDoesNot() {
        Community community = communityRepository.save(new Community("archived", 1L));
        membershipService.join("archived", 42L);

        // Load a fresh copy: the instance from before join still holds the old member_count.
        Community stored = communityRepository.findById(community.getId()).orElseThrow();
        stored.deactivate();
        communityRepository.save(stored);

        membershipService.leave("archived", 42L);

        assertThat(communityMemberRepository.existsById(new CommunityMemberId(community.getId(), 42L))).isFalse();
        assertThat(communityRepository.findById(community.getId()).orElseThrow().getMemberCount()).isZero();

        assertThatThrownBy(() -> membershipService.join("archived", 7L))
                .isInstanceOf(CommunityNotFoundException.class);
    }

    @Test
    void myCommunities_skipsInactiveAndOrdersByMostRecentJoin() {
        Community backend = communityRepository.save(new Community("backend", 1L));
        Community frontend = communityRepository.save(new Community("frontend", 1L));
        Community archived = communityRepository.save(new Community("archived", 1L));
        archived.deactivate();
        communityRepository.save(archived);

        communityMemberRepository.saveAll(List.of(
                member(backend.getId(), Instant.parse("2026-01-01T00:00:00Z")),
                member(frontend.getId(), Instant.parse("2026-02-01T00:00:00Z")),
                member(archived.getId(), Instant.parse("2026-03-01T00:00:00Z"))));

        PageDTO<CommunityDTO> result = membershipService.findMyCommunities(42L, 0, 10);

        assertThat(result.content()).extracting(CommunityDTO::name).containsExactly("frontend", "backend");
        assertThat(result.totalElements()).isEqualTo(2);
    }

    @Test
    void publicReads_markOnlyTheViewersOwnMemberships() {
        communityRepository.save(new Community("backend", 1L));
        communityRepository.save(new Community("frontend", 1L));
        membershipService.join("backend", 42L);
        membershipService.join("frontend", 7L);

        PageDTO<CommunityDTO> asMember = communityService.findCommunities(CommunitySort.NEW, null, 0, 10, 42L);
        PageDTO<CommunityDTO> asVisitor = communityService.findCommunities(CommunitySort.NEW, null, 0, 10, null);

        assertThat(asMember.content()).extracting(CommunityDTO::name, CommunityDTO::joined)
                .containsExactlyInAnyOrder(tuple("backend", true), tuple("frontend", false));
        assertThat(asVisitor.content()).extracting(CommunityDTO::joined).containsOnly(false);
        assertThat(communityService.getCommunity("backend", 42L).joined()).isTrue();
        assertThat(communityService.getCommunity("frontend", 42L).joined()).isFalse();
    }

    @Test
    void joinedCommunityIds_skipsInactiveCommunitiesAndOtherUsers() {
        Community backend = communityRepository.save(new Community("backend", 1L));
        Community frontend = communityRepository.save(new Community("frontend", 1L));
        Community archived = communityRepository.save(new Community("archived", 1L));
        Community someoneElses = communityRepository.save(new Community("other", 1L));
        archived.deactivate();
        communityRepository.save(archived);

        communityMemberRepository.saveAll(List.of(
                member(backend.getId(), Instant.parse("2026-01-01T00:00:00Z")),
                member(frontend.getId(), Instant.parse("2026-02-01T00:00:00Z")),
                member(archived.getId(), Instant.parse("2026-03-01T00:00:00Z")),
                new CommunityMember(new CommunityMemberId(someoneElses.getId(), 7L))));

        assertThat(membershipService.joinedCommunityIds(42L).communityIds())
                .containsExactlyInAnyOrder(backend.getId(), frontend.getId());
    }

    private static CommunityMember member(long communityId, Instant joinedAt) {
        CommunityMember member = new CommunityMember(new CommunityMemberId(communityId, 42L));
        ReflectionTestUtils.setField(member, "joinedAt", joinedAt);
        return member;
    }

    @Test
    void concurrentJoinsCountExactlyOncePerUser() throws Exception {
        int users = 8;
        Community community = communityRepository.save(new Community("backend", 0L));
        ExecutorService executor = Executors.newFixedThreadPool(users);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();

        try {
            for (long i = 0; i < users; i++) {
                long userId = 100 + i;
                results.add(executor.submit(() -> {
                    start.await();
                    membershipService.join("backend", userId);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                result.get(60, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(communityMemberRepository.count()).isEqualTo(users);
        assertThat(communityRepository.findById(community.getId()).orElseThrow().getMemberCount())
                .isEqualTo(users);
    }
}
