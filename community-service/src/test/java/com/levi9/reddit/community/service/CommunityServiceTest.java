package com.levi9.reddit.community.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.levi9.reddit.community.client.PostServiceClient;
import com.levi9.reddit.community.dto.CommunityDTO;
import com.levi9.reddit.community.dto.CommunityDetailDTO;
import com.levi9.reddit.community.dto.CommunitySort;
import com.levi9.reddit.community.dto.InternalCommunityDTO;
import com.levi9.reddit.community.dto.PageDTO;
import com.levi9.reddit.community.entity.Community;
import com.levi9.reddit.community.exception.CommunityNotFoundException;
import com.levi9.reddit.community.exception.ConflictException;
import com.levi9.reddit.community.entity.CommunityMemberId;
import com.levi9.reddit.community.repository.CommunityMemberRepository;
import com.levi9.reddit.community.repository.CommunityRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class CommunityServiceTest {

    @Mock
    private CommunityRepository communities;

    @Mock
    private PostServiceClient postServiceClient;

    @Mock
    private CommunityMemberRepository members;

    @InjectMocks
    private CommunityService service;

    @Test
    void adminWithoutStatusIncludesBothStatesWithGlobalSortingAndPaging() {
        Community active = new Community("frontend", 42L);
        Community inactive = new Community("retired", 42L);
        inactive.deactivate();
        when(communities.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(active, inactive)));

        var result = service.findAdminCommunities(null, CommunitySort.TOP, null, 2, 10);

        assertThat(result.content()).extracting(c -> c.active()).containsExactly(true, false);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(communities).findAll(pageable.capture());
        assertThat(pageable.getValue()).isEqualTo(PageRequest.of(2, 10,
                Sort.by(Sort.Order.desc("memberCount"), Sort.Order.desc("id"))));
    }

    @Test
    void adminNameSearchDoesNotApplyAStatusPredicate() {
        when(communities.findByNameContainingIgnoreCase(eq("front"), any())).thenReturn(page(new Community("frontend", 42L)));
        service.findAdminCommunities(null, CommunitySort.NEW, " front ", 0, 10);
        verify(communities).findByNameContainingIgnoreCase(eq("front"), any());
    }

    @Test
    void adminCanRestrictEitherState() {
        when(communities.findByActiveTrue(any())).thenReturn(page(new Community("frontend", 42L)));
        when(communities.findByActiveFalseAndNameContainingIgnoreCase(eq("old"), any())).thenReturn(page(new Community("old", 42L)));
        service.findAdminCommunities(true, CommunitySort.NEW, null, 0, 10);
        service.findAdminCommunities(false, CommunitySort.NEW, "old", 0, 10);
        verify(communities).findByActiveTrue(any());
        verify(communities).findByActiveFalseAndNameContainingIgnoreCase(eq("old"), any());
    }

    @Test
    void findCommunities_mapsOnlyNameAndMemberCountAndSortsByNewest() {
        Community community = new Community("backend", 42L);
        community.updateMemberCount(7);
        when(communities.findByActiveTrue(any())).thenReturn(page(community));

        PageDTO<CommunityDTO> result = service.findCommunities(CommunitySort.NEW, null, 0, 20, null);

        assertThat(result.content()).containsExactly(new CommunityDTO("backend", 7, false));
        assertThat(result.totalElements()).isEqualTo(1);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(communities).findByActiveTrue(pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
    }

    @Test
    void findCommunities_withTopSortsByMemberCount() {
        when(communities.findByActiveTrue(any())).thenReturn(page(new Community("backend", 42L)));

        service.findCommunities(CommunitySort.TOP, null, 0, 20, null);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(communities).findByActiveTrue(pageable.capture());
        assertThat(pageable.getValue().getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("memberCount"), Sort.Order.desc("id")));
    }

    @Test
    void findCommunities_withNameUsesTheFilteredQuery() {
        Community community = new Community("backend", 42L);
        community.updateMemberCount(7);
        when(communities.findByActiveTrueAndNameContainingIgnoreCase(eq("back"), any()))
                .thenReturn(page(community));

        PageDTO<CommunityDTO> result =
                service.findCommunities(CommunitySort.NEW, "  back  ", 0, 20, null);

        assertThat(result.content()).containsExactly(new CommunityDTO("backend", 7, false));
        verify(communities).findByActiveTrueAndNameContainingIgnoreCase(eq("back"), any());
        verify(communities, never()).findByActiveTrue(any());
    }

    @Test
    void findCommunities_withBlankNameUsesTheUnfilteredQuery() {
        when(communities.findByActiveTrue(any())).thenReturn(page(new Community("backend", 42L)));

        service.findCommunities(CommunitySort.NEW, "   ", 0, 20, null);

        verify(communities).findByActiveTrue(any());
        verify(communities, never()).findByActiveTrueAndNameContainingIgnoreCase(any(), any());
    }

    @Test
    void findInactiveCommunities_usesInactiveQueryAndMapsOnlyNameAndMemberCount() {
        Community archived = new Community("archived", 42L);
        archived.updateMemberCount(3);
        archived.deactivate();
        when(communities.findByActiveFalse(any())).thenReturn(page(archived));

        PageDTO<CommunityDTO> result = service.findInactiveCommunities(CommunitySort.NEW, null, 0, 20);

        assertThat(result.content()).containsExactly(new CommunityDTO("archived", 3, false));
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(communities).findByActiveFalse(pageable.capture());
        assertThat(pageable.getValue().getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
    }

    @Test
    void findInactiveCommunities_withTopSortsByMemberCount() {
        when(communities.findByActiveFalse(any())).thenReturn(page(new Community("archived", 42L)));

        service.findInactiveCommunities(CommunitySort.TOP, null, 0, 20);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(communities).findByActiveFalse(pageable.capture());
        assertThat(pageable.getValue().getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("memberCount"), Sort.Order.desc("id")));
    }

    @Test
    void findInactiveCommunities_withNameUsesFilteredQuery() {
        Community archived = new Community("archived", 42L);
        when(communities.findByActiveFalseAndNameContainingIgnoreCase(eq("arch"), any()))
                .thenReturn(page(archived));

        PageDTO<CommunityDTO> result = service.findInactiveCommunities(CommunitySort.NEW, "  arch  ", 0, 20);

        assertThat(result.content()).containsExactly(new CommunityDTO("archived", 0, false));
        verify(communities).findByActiveFalseAndNameContainingIgnoreCase(eq("arch"), any());
        verify(communities, never()).findByActiveFalse(any());
    }

    @Test
    void getCommunity_returnsAllDetails() {
        Community community = new Community("backend", 42L);
        community.updateDescription("Backend discussion");
        community.updateMemberCount(7);
        when(communities.findActiveByName("backend")).thenReturn(Optional.of(community));

        CommunityDetailDTO result = service.getCommunity("backend", null);

        assertThat(result.id()).isEqualTo(community.getId());
        assertThat(result.name()).isEqualTo("backend");
        assertThat(result.description()).isEqualTo("Backend discussion");
        assertThat(result.memberCount()).isEqualTo(7);
        assertThat(result.createdAt()).isEqualTo(community.getCreatedAt());
    }

    @Test
    void findCommunities_withViewer_marksOnlyTheJoinedCommunitiesWithOneQuery() {
        Community backend = withId(new Community("backend", 42L), 1L);
        Community frontend = withId(new Community("frontend", 42L), 2L);
        when(communities.findByActiveTrue(any())).thenReturn(new PageImpl<>(List.of(backend, frontend)));
        when(members.findJoinedCommunityIds(5L, List.of(1L, 2L))).thenReturn(Set.of(2L));

        PageDTO<CommunityDTO> result = service.findCommunities(CommunitySort.NEW, null, 0, 20, 5L);

        assertThat(result.content()).containsExactly(
                new CommunityDTO("backend", 0, false), new CommunityDTO("frontend", 0, true));
    }

    @Test
    void findCommunities_withoutViewer_neverLooksUpMemberships() {
        when(communities.findByActiveTrue(any())).thenReturn(page(new Community("backend", 42L)));

        PageDTO<CommunityDTO> result = service.findCommunities(CommunitySort.NEW, null, 0, 20, null);

        assertThat(result.content()).extracting(CommunityDTO::joined).containsExactly(false);
        verifyNoInteractions(members);
    }

    @Test
    void getCommunity_withMemberViewer_isJoined() {
        Community community = withId(new Community("backend", 42L), 1L);
        when(communities.findActiveByName("backend")).thenReturn(Optional.of(community));
        when(members.existsById(new CommunityMemberId(1L, 5L))).thenReturn(true);

        assertThat(service.getCommunity("backend", 5L).joined()).isTrue();
    }

    @Test
    void getCommunity_withoutViewer_isNotJoinedAndNeverLooksUpMembership() {
        when(communities.findActiveByName("backend")).thenReturn(Optional.of(new Community("backend", 42L)));

        assertThat(service.getCommunity("backend", null).joined()).isFalse();
        verifyNoInteractions(members);
    }

    @Test
    void getCommunity_missingOrInactive_throwsNotFound() {
        when(communities.findActiveByName("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getCommunity("missing", null))
                .isInstanceOf(CommunityNotFoundException.class)
                .hasMessage("Community not found: missing");
    }

    @Test
    void getActiveById_returnsNameAndStatus() {
        Community community = new Community("backend", 1L);
        when(communities.findById(7L)).thenReturn(Optional.of(community));

        InternalCommunityDTO result = service.getActiveById(7L);

        assertThat(result).isEqualTo(new InternalCommunityDTO("backend", true));
    }

    @Test
    void getActiveById_missingOrInactive_throwsNotFound() {
        when(communities.findById(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getActiveById(7L))
                .isInstanceOf(CommunityNotFoundException.class)
                .hasMessage("Community not found by id: 7");

        Community inactive = new Community("backend", 1L);
        inactive.deactivate();
        when(communities.findById(8L)).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> service.getActiveById(8L))
                .isInstanceOf(CommunityNotFoundException.class);
    }

    @Test
    void create_usesTheCallerAsCreatorAndStoresTheNameAsGiven() {
        when(communities.findByName("backend")).thenReturn(Optional.empty());
        when(communities.save(any(Community.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CommunityDetailDTO result = service.create("backend", "Backend discussion", 1L);

        assertThat(result.name()).isEqualTo("backend");
        assertThat(result.description()).isEqualTo("Backend discussion");

        ArgumentCaptor<Community> captor = ArgumentCaptor.forClass(Community.class);
        verify(communities).save(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("backend");
        assertThat(captor.getValue().getCreatorId()).isEqualTo(1L);
        assertThat(captor.getValue().getDescription()).isEqualTo("Backend discussion");
        assertThat(captor.getValue().isActive()).isTrue();
    }

    @Test
    void create_withTakenName_throwsConflict() {
        when(communities.findByName("backend")).thenReturn(Optional.of(new Community("backend", 2L)));

        assertThatThrownBy(() -> service.create("backend", null, 1L))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Community name is already taken: backend");
    }

    @Test
    void updateDescription_changesOnlyTheDescription() {
        Community community = new Community("backend", 1L);
        when(communities.findByName("backend")).thenReturn(Optional.of(community));

        service.updateDescription("backend", "New description");

        assertThat(community.getDescription()).isEqualTo("New description");
        assertThat(community.isActive()).isTrue();
    }

    @Test
    void deactivate_removesPostsThenShutsDownPermanently() {
        Community community = new Community("backend", 1L);
        ReflectionTestUtils.setField(community, "id", 7L);
        when(communities.findByName("backend")).thenReturn(Optional.of(community));

        service.deactivate("backend", 42L);

        assertThat(community.isActive()).isFalse();
        verify(postServiceClient).removePosts(7L, 42L);
    }

    @Test
    void deactivate_missingCommunity_doesNotCallPostService() {
        when(communities.findByName("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deactivate("missing", 42L))
                .isInstanceOf(CommunityNotFoundException.class)
                .hasMessage("Community not found: missing");
        verifyNoInteractions(postServiceClient);
    }

    @Test
    void adminWritesOnMissingCommunity_throwNotFound() {
        when(communities.findByName("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateDescription("missing", "text"))
                .isInstanceOf(CommunityNotFoundException.class)
                .hasMessage("Community not found: missing");
    }

    private static Community withId(Community community, long id) {
        ReflectionTestUtils.setField(community, "id", id);
        return community;
    }

    private static <T> Page<T> page(T item) {
        return new PageImpl<>(List.of(item), PageRequest.of(0, 20), 1);
    }
}
