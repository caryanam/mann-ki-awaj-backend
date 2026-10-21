package com.mka.service;

import com.mka.dto.request.*;
import com.mka.dto.response.*;
import com.mka.entity.*;
import com.mka.enums.ModerationStatus;
import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
import com.mka.exception.BadRequestException;
import com.mka.exception.ResourceAlreadyExistsException;
import com.mka.exception.ResourceNotFoundException;
import com.mka.exception.UnauthorizedException;
import com.mka.repository.PulseAuditLogRepository;
import com.mka.repository.PulseCandidateRepository;
import com.mka.repository.PulseItemRepository;
import com.mka.repository.PulseSourceRepository;
import com.mka.service.impl.PulseCandidateServiceImpl;
import com.mka.service.impl.PulseDiscoveryServiceImpl;
import com.mka.service.impl.PulseItemAdminServiceImpl;
import com.mka.service.impl.PulseSourceServiceImpl;
import com.mka.util.AdminSecurityUtil;
import com.mka.util.UrlSecurityValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PulseStep3AdminAndDiscoveryServiceTest {

    // --- Repositories ---
    @Mock
    private PulseSourceRepository sourceRepository;
    @Mock
    private PulseCandidateRepository candidateRepository;
    @Mock
    private PulseItemRepository itemRepository;
    @Mock
    private PulseAuditLogRepository auditLogRepository;
    @Mock
    private PostService postService;
    @Mock
    private com.mka.repository.PulseReactionRepository pulseReactionRepository;
    @Mock
    private com.mka.repository.UserRepository userRepository;
    @Mock
    private com.mka.repository.PostRepository postRepository;
    @Mock
    private com.mka.repository.CommentRepository commentRepository;
    @Mock
    private com.mka.repository.CommentLikeRepository commentLikeRepository;
    @Mock
    private com.mka.repository.CommentReactionRepository commentReactionRepository;

    // --- Services under test ---
    @InjectMocks
    private PulseSourceServiceImpl sourceService;
    @InjectMocks
    private PulseCandidateServiceImpl candidateService;
    @InjectMocks
    private PulseItemAdminServiceImpl itemAdminService;
    @InjectMocks
    private PulseDiscoveryServiceImpl discoveryService;

    private static final String ADMIN_EMAIL = "admin@awaaj.in";

    // =========================================================================
    // 1. ADMIN SOURCE MANAGEMENT & SSRF VALIDATION
    // =========================================================================
    @Nested
    @DisplayName("Admin Source Management Tests")
    class SourceManagementTests {

        @Test
        @DisplayName("createSource: successfully creates safe public feed and logs audit")
        void createSource_Success() {
            CreatePulseSourceRequest req = CreatePulseSourceRequest.builder()
                    .name("The Hindu News")
                    .feedUrl("https://www.thehindu.com/news/national/feeder/default.rss")
                    .siteUrl("https://www.thehindu.com")
                    .category("POLITICS")
                    .isActive(true)
                    .build();

            when(sourceRepository.existsByFeedUrl(anyString())).thenReturn(false);
            when(sourceRepository.save(any(PulseSource.class))).thenAnswer(invocation -> {
                PulseSource s = invocation.getArgument(0);
                s.setId(101L);
                return s;
            });

            PulseSourceResponse resp = sourceService.createSource(req, ADMIN_EMAIL);

            assertThat(resp).isNotNull();
            assertThat(resp.getId()).isEqualTo(101L);
            assertThat(resp.getName()).isEqualTo("The Hindu News");
            assertThat(resp.getCategory()).isEqualTo("POLITICS");

            verify(auditLogRepository).save(argThat(log ->
                    log.getAction().equals("CREATE_SOURCE") && log.getAdminEmail().equals(ADMIN_EMAIL)));
        }

        @Test
        @DisplayName("createSource: rejects SSRF attacks targeting localhost, 127.0.0.1, or private networks")
        void createSource_RejectsSSRF() {
            List<String> unsafeUrls = List.of(
                    "http://localhost:8080/feed.xml",
                    "http://127.0.0.1/rss",
                    "http://192.168.1.1/feed",
                    "http://10.0.0.1/rss",
                    "http://169.254.169.254/latest/meta-data/",
                    "file:///etc/passwd",
                    "ftp://internal.corp/feed"
            );

            for (String unsafeUrl : unsafeUrls) {
                CreatePulseSourceRequest req = CreatePulseSourceRequest.builder()
                        .name("Malicious Feed")
                        .feedUrl(unsafeUrl)
                        .build();

                assertThatThrownBy(() -> sourceService.createSource(req, ADMIN_EMAIL))
                        .isInstanceOf(BadRequestException.class);
            }

            verify(sourceRepository, never()).save(any());
        }

        @Test
        @DisplayName("createSource: prevents duplicate feed URLs")
        void createSource_DuplicateFeedUrlThrows() {
            CreatePulseSourceRequest req = CreatePulseSourceRequest.builder()
                    .name("Existing Feed")
                    .feedUrl("https://news.google.com/rss")
                    .build();

            when(sourceRepository.existsByFeedUrl(anyString())).thenReturn(true);

            assertThatThrownBy(() -> sourceService.createSource(req, ADMIN_EMAIL))
                    .isInstanceOf(ResourceAlreadyExistsException.class);
        }

        @Test
        @DisplayName("toggleSourceActive: toggles active state and logs audit")
        void toggleSourceActive_Success() {
            PulseSource source = PulseSource.builder().name("BBC Hindi").feedUrl("https://bbc.com/hindi.xml").isActive(true).build();
            source.setId(5L);

            when(sourceRepository.findById(5L)).thenReturn(Optional.of(source));
            when(sourceRepository.save(any(PulseSource.class))).thenAnswer(i -> i.getArgument(0));

            PulseSourceResponse resp = sourceService.toggleSourceActive(5L, ADMIN_EMAIL);

            assertThat(resp.getIsActive()).isFalse();
            verify(auditLogRepository).save(argThat(log ->
                    log.getAction().equals("TOGGLE_SOURCE_ACTIVE") && log.getAdminEmail().equals(ADMIN_EMAIL)));
        }
    }

    // =========================================================================
    // 2. CANDIDATE EDITORIAL WORKFLOW & DUPLICATE PREVENTION
    // =========================================================================
    @Nested
    @DisplayName("Candidate Editorial Workflow Tests")
    class CandidateWorkflowTests {

        @Test
        @DisplayName("approveCandidate: converts candidate into PulseItem and records audit trail")
        void approveCandidate_Success() {
            PulseSource source = PulseSource.builder().name("ANI News").category("NATIONAL").build();
            source.setId(1L);

            PulseCandidate candidate = PulseCandidate.builder()
                    .source(source)
                    .title("ISRO prepares for Gaganyaan launch test")
                    .summary("Test flight scheduled for next week.")
                    .content("Detailed mission content...")
                    .sourceUrl("https://ani.news/isro-gaganyaan")
                    .sourceUrlHash("hash123")
                    .status(PublicationStatus.PENDING_REVIEW)
                    .build();
            candidate.setId(20L);

            when(candidateRepository.findById(20L)).thenReturn(Optional.of(candidate));
            when(itemRepository.existsByCandidateId(20L)).thenReturn(false);
            when(itemRepository.save(any(PulseItem.class))).thenAnswer(invocation -> {
                PulseItem item = invocation.getArgument(0);
                item.setId(500L);
                return item;
            });

            ApproveCandidateRequest request = ApproveCandidateRequest.builder()
                    .placement(PulsePlacement.FEATURED_PULSE)
                    .featuredPriority(10)
                    .build();

            PulseItemResponse response = candidateService.approveCandidate(20L, request, ADMIN_EMAIL);

            assertThat(response).isNotNull();
            assertThat(response.getId()).isEqualTo(500L);
            assertThat(response.getTitle()).isEqualTo("ISRO prepares for Gaganyaan launch test");
            assertThat(candidate.getStatus()).isEqualTo(PublicationStatus.APPROVED);

            verify(candidateRepository).save(candidate);
            verify(itemRepository).save(any(PulseItem.class));
            verify(auditLogRepository).save(argThat(log ->
                    log.getAction().equals("APPROVE_CANDIDATE") && log.getPulseItem().getId().equals(500L)));
        }

        @Test
        @DisplayName("approveCandidate: blocks duplicate approval of already approved candidate")
        void approveCandidate_DuplicateApprovalBlocked() {
            PulseCandidate candidate = PulseCandidate.builder()
                    .title("Already Approved")
                    .sourceUrl("https://test.com/news")
                    .sourceUrlHash("hash456")
                    .status(PublicationStatus.APPROVED)
                    .build();
            candidate.setId(21L);

            when(candidateRepository.findById(21L)).thenReturn(Optional.of(candidate));

            assertThatThrownBy(() -> candidateService.approveCandidate(21L, null, ADMIN_EMAIL))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("already been approved");

            verify(itemRepository, never()).save(any());
        }

        @Test
        @DisplayName("rejectCandidate: sets status to REJECTED with reason and logs audit")
        void rejectCandidate_Success() {
            PulseCandidate candidate = PulseCandidate.builder()
                    .title("Irrelevant item")
                    .sourceUrl("https://test.com/irrelevant")
                    .sourceUrlHash("hash789")
                    .status(PublicationStatus.PENDING_REVIEW)
                    .build();
            candidate.setId(22L);

            when(candidateRepository.findById(22L)).thenReturn(Optional.of(candidate));

            RejectCandidateRequest req = RejectCandidateRequest.builder()
                    .reason("Duplicate syndicated wire report")
                    .build();

            candidateService.rejectCandidate(22L, req, ADMIN_EMAIL);

            assertThat(candidate.getStatus()).isEqualTo(PublicationStatus.REJECTED);
            verify(candidateRepository).save(candidate);
            verify(auditLogRepository).save(argThat(log ->
                    log.getAction().equals("REJECT_CANDIDATE") && log.getDetails().contains("Duplicate syndicated wire report")));
        }

        @Test
        @DisplayName("getCandidates: filters candidates by category successfully")
        void getCandidates_WithCategoryFilter() {
            PulseSource source = PulseSource.builder().name("ESPN").category("SPORTS").build();
            PulseCandidate candidate = PulseCandidate.builder()
                    .source(source)
                    .category("SPORTS")
                    .title("Cricket World Cup updates")
                    .status(PublicationStatus.PENDING_REVIEW)
                    .build();

            Page<PulseCandidate> mockPage = new PageImpl<>(List.of(candidate));
            when(candidateRepository.findAdminCandidates(eq(PublicationStatus.PENDING_REVIEW), isNull(), eq("SPORTS"), any(Pageable.class)))
                    .thenReturn(mockPage);

            Page<PulseCandidateResponse> result = candidateService.getCandidates(PublicationStatus.PENDING_REVIEW, null, "SPORTS", PageRequest.of(0, 10));

            assertThat(result).isNotNull();
            assertThat(result.getContent()).hasSize(1);
            assertThat(result.getContent().get(0).getCategory()).isEqualTo("SPORTS");
            verify(candidateRepository).findAdminCandidates(eq(PublicationStatus.PENDING_REVIEW), isNull(), eq("SPORTS"), any(Pageable.class));
        }

        @Test
        @DisplayName("getCandidateCategoryCounts: aggregates and maps category counts correctly")
        void getCandidateCategoryCounts_Success() {
            when(candidateRepository.countAdminCandidates(PublicationStatus.PENDING_REVIEW, null)).thenReturn(10L);
            List<Object[]> mockRows = List.of(
                    new Object[]{"GENERAL_NEWS", 5L},
                    new Object[]{"SPORTS", 3L},
                    new Object[]{"ENTERTAINMENT", 2L}
            );
            when(candidateRepository.countCandidatesByCategory(PublicationStatus.PENDING_REVIEW, null)).thenReturn(mockRows);

            java.util.Map<String, Long> counts = candidateService.getCandidateCategoryCounts(PublicationStatus.PENDING_REVIEW, null);

            assertThat(counts).isNotNull();
            assertThat(counts.get("ALL")).isEqualTo(10L);
            assertThat(counts.get("GENERAL_NEWS")).isEqualTo(5L);
            assertThat(counts.get("SPORTS")).isEqualTo(3L);
            assertThat(counts.get("ENTERTAINMENT")).isEqualTo(2L);
            assertThat(counts.get("TECHNOLOGY")).isEqualTo(0L);
        }

        @Test
        @DisplayName("approveCandidate: applies editorial category override and persists to PulseItem")
        void approveCandidate_WithCategoryOverride() {
            PulseSource source = PulseSource.builder().name("General Wire").category("GENERAL_NEWS").build();
            PulseCandidate candidate = PulseCandidate.builder()
                    .source(source)
                    .category("GENERAL_NEWS")
                    .title("AI breakthrough in quantum computing")
                    .sourceUrl("https://wire.com/quantum-ai")
                    .sourceUrlHash("hash_quantum")
                    .status(PublicationStatus.PENDING_REVIEW)
                    .build();
            candidate.setId(45L);

            when(candidateRepository.findById(45L)).thenReturn(Optional.of(candidate));
            when(itemRepository.existsByCandidateId(45L)).thenReturn(false);
            when(itemRepository.save(any(PulseItem.class))).thenAnswer(invocation -> invocation.getArgument(0));

            ApproveCandidateRequest request = ApproveCandidateRequest.builder()
                    .category("TECHNOLOGY")
                    .placement(PulsePlacement.NORMAL_FEED)
                    .build();

            PulseItemResponse response = candidateService.approveCandidate(45L, request, ADMIN_EMAIL);

            assertThat(response).isNotNull();
            assertThat(response.getTopic()).isEqualTo("TECHNOLOGY");
            assertThat(candidate.getCategory()).isEqualTo("TECHNOLOGY");
            verify(candidateRepository).save(candidate);
        }
    }

    // =========================================================================
    // 3. PULSE ITEM EDITORIAL MANAGEMENT & INDEPENDENT STATUSES
    // =========================================================================
    @Nested
    @DisplayName("Pulse Item Management Tests")
    class PulseItemManagementTests {

        @Test
        @DisplayName("createPulseItem: direct admin authored item with scheduled publication")
        void createPulseItem_ScheduledPublication() {
            Instant futureTime = Instant.now().plus(2, ChronoUnit.DAYS);
            CreatePulseItemRequest req = CreatePulseItemRequest.builder()
                    .title("Union Budget 2026 Discussion Hub")
                    .summary("Full analysis and citizen opinions.")
                    .topic("ECONOMY")
                    .publicationStatus(PublicationStatus.SCHEDULED)
                    .placement(PulsePlacement.FEATURED_PULSE)
                    .publishedAt(futureTime)
                    .build();

            when(itemRepository.save(any(PulseItem.class))).thenAnswer(i -> {
                PulseItem item = i.getArgument(0);
                item.setId(301L);
                return item;
            });

            PulseItemResponse resp = itemAdminService.createPulseItem(req, ADMIN_EMAIL);

            assertThat(resp.getId()).isEqualTo(301L);
            assertThat(resp.getPublicationStatus()).isEqualTo(PublicationStatus.SCHEDULED);
            assertThat(resp.getPublishedAt()).isEqualTo(futureTime);
            verify(auditLogRepository).save(argThat(log -> log.getAction().equals("CREATE_PULSE_ITEM")));
        }

        @Test
        @DisplayName("createPulseItem: fails when SCHEDULED status has no publishedAt timestamp")
        void createPulseItem_ScheduledMissingTimeThrows() {
            CreatePulseItemRequest req = CreatePulseItemRequest.builder()
                    .title("Union Budget 2026")
                    .topic("ECONOMY")
                    .publicationStatus(PublicationStatus.SCHEDULED)
                    .publishedAt(null)
                    .build();

            assertThatThrownBy(() -> itemAdminService.createPulseItem(req, ADMIN_EMAIL))
                    .isInstanceOf(BadRequestException.class);
        }

        @Test
        @DisplayName("updatePlacement: transition from FEATURED_PULSE to NORMAL_FEED clears promotion end time")
        void updatePlacement_MoveToNormalFeed() {
            PulseItem item = PulseItem.builder()
                    .title("National Education Policy Debate")
                    .placement(PulsePlacement.FEATURED_PULSE)
                    .featuredPriority(5)
                    .promotionEndTime(Instant.now().plus(1, ChronoUnit.DAYS))
                    .build();
            item.setId(401L);

            when(itemRepository.findById(401L)).thenReturn(Optional.of(item));
            when(itemRepository.save(any(PulseItem.class))).thenAnswer(i -> i.getArgument(0));

            UpdatePulseItemPlacementRequest req = UpdatePulseItemPlacementRequest.builder()
                    .placement(PulsePlacement.NORMAL_FEED)
                    .featuredPriority(0)
                    .build();

            PulseItemResponse resp = itemAdminService.updatePlacement(401L, req, ADMIN_EMAIL);

            assertThat(resp.getPlacement()).isEqualTo(PulsePlacement.NORMAL_FEED);
            assertThat(item.getPromotionEndTime()).isNull();
            verify(auditLogRepository).save(argThat(log -> log.getAction().equals("UPDATE_PLACEMENT")));
        }

        @Test
        @DisplayName("updateModerationStatus: hiding item updates moderation status to HIDDEN without altering publication status")
        void updateModerationStatus_HideItem() {
            PulseItem item = PulseItem.builder()
                    .title("Controversial Topic")
                    .publicationStatus(PublicationStatus.PUBLISHED)
                    .moderationStatus(ModerationStatus.VISIBLE)
                    .build();
            item.setId(402L);

            when(itemRepository.findById(402L)).thenReturn(Optional.of(item));
            when(itemRepository.save(any(PulseItem.class))).thenAnswer(i -> i.getArgument(0));

            UpdatePulseItemModerationRequest req = UpdatePulseItemModerationRequest.builder()
                    .moderationStatus(ModerationStatus.HIDDEN)
                    .reason("Pending investigation under community guidelines")
                    .build();

            PulseItemResponse resp = itemAdminService.updateModerationStatus(402L, req, ADMIN_EMAIL);

            assertThat(resp.getModerationStatus()).isEqualTo(ModerationStatus.HIDDEN);
            // Publication status remains independent
            assertThat(item.getPublicationStatus()).isEqualTo(PublicationStatus.PUBLISHED);
            verify(auditLogRepository).save(argThat(log -> log.getAction().equals("HIDE_PULSE_ITEM")));
        }

        @Test
        @DisplayName("deletePulseItemPermanently: safely deletes standalone item with reactions and writes terminal audit")
        void deletePulseItemPermanently_NoComments() {
            PulseItem item = PulseItem.builder()
                    .title("Outdated News Article")
                    .topic("TECHNOLOGY")
                    .publicationStatus(PublicationStatus.PUBLISHED)
                    .moderationStatus(ModerationStatus.VISIBLE)
                    .publishedAt(Instant.now().minus(5, ChronoUnit.DAYS))
                    .build();
            item.setId(501L);

            when(itemRepository.findById(501L)).thenReturn(Optional.of(item));
            when(commentRepository.countByPulseItemId(501L)).thenReturn(0L);
            when(postRepository.countByPulseItemId(501L)).thenReturn(0L);
            when(pulseReactionRepository.countByPulseItemId(501L)).thenReturn(3L);
            when(commentRepository.findIdsByPulseItemId(501L)).thenReturn(Collections.emptyList());

            itemAdminService.deletePulseItemPermanently(501L, ADMIN_EMAIL, "Old news cycle completed");

            // Verify terminal audit log saved
            verify(auditLogRepository).save(argThat(log ->
                    log.getAction().equals("PERMANENT_DELETE") &&
                    log.getAdminEmail().equals(ADMIN_EMAIL) &&
                    log.getDetails().contains("Permanently deleted PulseItem #501") &&
                    log.getDetails().contains("Old news cycle completed")));

            // Verify takes detached
            verify(postRepository).detachPulseItemFromPosts(501L);

            // Verify reactions deleted
            verify(pulseReactionRepository).deleteByPulseItemId(501L);

            // Verify item deleted
            verify(itemRepository).delete(item);
        }

        @Test
        @DisplayName("deletePulseItemPermanently: decouples user takes, cleans up discussion comments, replies and likes")
        void deletePulseItemPermanently_WithCommentsTakesAndReactions() {
            PulseCandidate candidate = PulseCandidate.builder().title("Candidate wire").sourceUrl("https://wire.com/1").sourceUrlHash("h1").build();
            candidate.setId(99L);

            PulseItem item = PulseItem.builder()
                    .candidate(candidate)
                    .title("Headline with Comments and Takes")
                    .topic("SPORTS")
                    .publicationStatus(PublicationStatus.PUBLISHED)
                    .moderationStatus(ModerationStatus.VISIBLE)
                    .publishedAt(Instant.now().minus(1, ChronoUnit.DAYS))
                    .build();
            item.setId(502L);

            when(itemRepository.findById(502L)).thenReturn(Optional.of(item));
            when(commentRepository.countByPulseItemId(502L)).thenReturn(2L);
            when(postRepository.countByPulseItemId(502L)).thenReturn(4L);
            when(pulseReactionRepository.countByPulseItemId(502L)).thenReturn(7L);
            when(commentRepository.findIdsByPulseItemId(502L)).thenReturn(List.of(101L, 102L));

            itemAdminService.deletePulseItemPermanently(502L, ADMIN_EMAIL, "Replaced with breaking match results");

            // Audit
            verify(auditLogRepository).save(argThat(log ->
                    log.getAction().equals("PERMANENT_DELETE") &&
                    log.getDetails().contains("Impact: 2 comments, 4 takes, 7 reactions")));

            // Detach user takes so user-generated community posts are NOT deleted
            verify(postRepository).detachPulseItemFromPosts(502L);

            // Clean discussion comments & child replies
            verify(commentReactionRepository).deleteByCommentIdIn(List.of(101L, 102L));
            verify(commentLikeRepository).deleteByCommentIdIn(List.of(101L, 102L));
            verify(commentRepository).detachParentCommentForPulseItem(502L);
            verify(commentRepository).deleteByPulseItemId(502L);

            // Clean reactions
            verify(pulseReactionRepository).deleteByPulseItemId(502L);

            // Candidate unlinked
            assertThat(item.getCandidate()).isNull();

            // Item deleted
            verify(itemRepository).delete(item);
        }

        @Test
        @DisplayName("deletePulseItemPermanently: throws ResourceNotFoundException when item does not exist")
        void deletePulseItemPermanently_NotFound() {
            when(itemRepository.findById(999L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> itemAdminService.deletePulseItemPermanently(999L, ADMIN_EMAIL, "test"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Pulse item not found with id: 999");

            verify(itemRepository, never()).delete(any());
            verify(auditLogRepository, never()).save(any());
        }
    }

    // =========================================================================
    // 4. PUBLIC DISCOVERY APIS & STRICT FILTERING
    // =========================================================================
    @Nested
    @DisplayName("Public Discovery Enforcement Tests")
    class PublicDiscoveryTests {

        @Test
        @DisplayName("getFeaturedPulseItems: strictly requires FEATURED_PULSE, PUBLISHED, VISIBLE, publishedAt <= now")
        void getFeatured_EnforcesRules() {
            PulseItem activeFeatured = PulseItem.builder()
                    .title("Active Featured Discussion")
                    .placement(PulsePlacement.FEATURED_PULSE)
                    .publicationStatus(PublicationStatus.PUBLISHED)
                    .moderationStatus(ModerationStatus.VISIBLE)
                    .publishedAt(Instant.now().minus(1, ChronoUnit.HOURS))
                    .featuredPriority(10)
                    .build();
            activeFeatured.setId(1L);

            when(itemRepository.findActiveFeaturedItems(any(Instant.class), any(Pageable.class)))
                    .thenReturn(List.of(activeFeatured));

            List<PulseItemResponse> result = discoveryService.getFeaturedPulseItems(5);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo(1L);
            assertThat(result.get(0).getTitle()).isEqualTo("Active Featured Discussion");
            // CandidateId must be hidden from public view
            assertThat(result.get(0).getCandidateId()).isNull();
        }

        @Test
        @DisplayName("getPublicPulseItemById: returns 404 if item is unpublished, scheduled, or hidden")
        void getPublicPulseItemById_NotFoundWhenNotLive() {
            when(itemRepository.findByIdAndPublicationStatusAndModerationStatusAndPublishedAtBefore(
                    eq(99L), eq(PublicationStatus.PUBLISHED), eq(ModerationStatus.VISIBLE), any(Instant.class)))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> discoveryService.getPublicPulseItemById(99L))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("not found or not currently available");
        }

        @Test
        @DisplayName("getPublicPulseItems: retrieves paginated discovery items excluding UNLISTED")
        void getPublicPulseItems_Success() {
            PulseItem liveItem = PulseItem.builder()
                    .title("Normal feed item")
                    .placement(PulsePlacement.NORMAL_FEED)
                    .publicationStatus(PublicationStatus.PUBLISHED)
                    .moderationStatus(ModerationStatus.VISIBLE)
                    .publishedAt(Instant.now().minus(2, ChronoUnit.HOURS))
                    .build();
            liveItem.setId(2L);

            when(itemRepository.findActivePublicItems(any(Instant.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(liveItem)));

            Page<PulseItemResponse> page = discoveryService.getPublicPulseItems(null, PageRequest.of(0, 10));

            assertThat(page.getContent()).hasSize(1);
            assertThat(page.getContent().get(0).getId()).isEqualTo(2L);
        }

        @Test
        @DisplayName("getPulseTakes: verifies item is live and delegates to postService")
        void getPulseTakes_Success() {
            PulseItem liveItem = PulseItem.builder()
                    .title("Live Pulse item")
                    .publicationStatus(PublicationStatus.PUBLISHED)
                    .moderationStatus(ModerationStatus.VISIBLE)
                    .publishedAt(Instant.now().minus(1, ChronoUnit.HOURS))
                    .build();
            liveItem.setId(10L);

            when(itemRepository.findByIdAndPublicationStatusAndModerationStatusAndPublishedAtBefore(
                    eq(10L), eq(PublicationStatus.PUBLISHED), eq(ModerationStatus.VISIBLE), any(Instant.class)))
                    .thenReturn(Optional.of(liveItem));

            PostResponse take = PostResponse.builder().id(55L).caption("My community take").build();
            when(postService.getPostsByPulseItemId(eq("user@awaaj.in"), eq(10L), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(take)));

            Page<PostResponse> page = discoveryService.getPulseTakes("user@awaaj.in", 10L, PageRequest.of(0, 10));

            assertThat(page.getContent()).hasSize(1);
            assertThat(page.getContent().get(0).getId()).isEqualTo(55L);
        }

        @Test
        @DisplayName("reactToPulseItem & toggleLike: manages pulse reactions and engagement counters safely")
        void reactToPulseItem_AndToggleLike_Success() {
            PulseItem liveItem = PulseItem.builder()
                    .title("Live Pulse item")
                    .publicationStatus(PublicationStatus.PUBLISHED)
                    .moderationStatus(ModerationStatus.VISIBLE)
                    .publishedAt(Instant.now().minus(1, ChronoUnit.HOURS))
                    .likeCount(0L)
                    .build();
            liveItem.setId(10L);

            com.mka.entity.User user = com.mka.entity.User.builder().email("user@awaaj.in").fullName("Test User").build();
            user.setId(77L);

            when(userRepository.findByEmail("user@awaaj.in")).thenReturn(Optional.of(user));
            when(itemRepository.findByIdAndPublicationStatusAndModerationStatusAndPublishedAtBefore(
                    eq(10L), eq(PublicationStatus.PUBLISHED), eq(ModerationStatus.VISIBLE), any(Instant.class)))
                    .thenReturn(Optional.of(liveItem));
            when(pulseReactionRepository.findByPulseItemIdAndUserId(10L, 77L)).thenReturn(Optional.empty());

            // 1. Toggle like (creates reaction, increments likeCount)
            PulseItemResponse liked = discoveryService.toggleLike("user@awaaj.in", 10L);
            assertThat(liked.getLikeCount()).isEqualTo(1L);
            verify(pulseReactionRepository).save(any(PulseReaction.class));
            verify(itemRepository).incrementLikeCount(10L);

            // 2. Toggle like again (removes reaction, decrements likeCount)
            PulseReaction existing = PulseReaction.builder().pulseItem(liveItem).user(user).reactionType(com.mka.enums.ReactionType.RELATE).build();
            when(pulseReactionRepository.findByPulseItemIdAndUserId(10L, 77L)).thenReturn(Optional.of(existing));

            PulseItemResponse unliked = discoveryService.toggleLike("user@awaaj.in", 10L);
            assertThat(unliked.getLikeCount()).isEqualTo(0L);
            verify(pulseReactionRepository).delete(existing);
            verify(itemRepository).decrementLikeCount(10L);
        }
    }

    // =========================================================================
    // 5. ADMIN SECURITY & PRINCIPAL EXTRACTION
    // =========================================================================
    @Nested
    @DisplayName("Admin Security & Principal Tests")
    class AdminSecurityTests {

        @Test
        @DisplayName("extractAdminEmail: extracts admin email correctly from authenticated UserDetails principal")
        void extractAdminEmail_Success() {
            User user = new User("chief_editor@awaaj.in", "pass",
                    List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
            Authentication auth = new UsernamePasswordAuthenticationToken(user, "pass", user.getAuthorities());

            String email = AdminSecurityUtil.extractAdminEmail(auth);
            assertThat(email).isEqualTo("chief_editor@awaaj.in");
        }

        @Test
        @DisplayName("extractAdminEmail: throws UnauthorizedException when authentication is null or anonymous")
        void extractAdminEmail_UnauthenticatedThrows() {
            assertThatThrownBy(() -> AdminSecurityUtil.extractAdminEmail(null))
                    .isInstanceOf(UnauthorizedException.class);

            Authentication anonAuth = new UsernamePasswordAuthenticationToken("anonymousUser", null);
            assertThatThrownBy(() -> AdminSecurityUtil.extractAdminEmail(anonAuth))
                    .isInstanceOf(UnauthorizedException.class);
        }
    }
}
