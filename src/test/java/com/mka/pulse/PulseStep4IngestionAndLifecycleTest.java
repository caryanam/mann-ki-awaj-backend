package com.mka.pulse;

import com.mka.entity.PulseAuditLog;
import com.mka.entity.PulseCandidate;
import com.mka.entity.PulseItem;
import com.mka.entity.PulseSource;
import com.mka.enums.ModerationStatus;
import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
import com.mka.exception.BadRequestException;
import com.mka.pulse.ingestion.*;
import com.mka.pulse.lifecycle.PulseLifecycleServiceImpl;
import com.mka.pulse.ranking.PulseEngagementMetrics;
import com.mka.pulse.ranking.PulseRankingCalculator;
import com.mka.repository.PulseAuditLogRepository;
import com.mka.repository.PulseCandidateRepository;
import com.mka.repository.PulseItemRepository;
import com.mka.repository.PulseSourceRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PulseStep4IngestionAndLifecycleTest {

    // --- Ingestion Mocks ---
    @Mock
    private PulseSourceRepository sourceRepository;
    @Mock
    private PulseCandidateRepository candidateRepository;
    @Mock
    private PulseFeedFetcher mockFeedFetcher;
    @Mock
    private PulseItemRepository itemRepository;
    @Mock
    private PulseAuditLogRepository auditLogRepository;

    @InjectMocks
    private PulseIngestionServiceImpl ingestionService;

    @InjectMocks
    private PulseLifecycleServiceImpl lifecycleService;

    @org.mockito.Spy
    private PulseFeedParser feedParser = new PulseFeedParser();
    private final PulseRankingCalculator rankingCalculator = new PulseRankingCalculator();

    // =========================================================================
    // 1. RSS 2.0 & ATOM PARSING TESTS
    // =========================================================================
    @Nested
    @DisplayName("RSS & Atom Feed Parsing Tests")
    class FeedParsingTests {

        @Test
        @DisplayName("parse: successfully parses RSS 2.0 feed with enclosures, dates and HTML sanitization")
        void parse_Rss20Success() {
            String rssXml = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
                      <channel>
                        <title>National Daily</title>
                        <link>https://nationaldaily.in</link>
                        <item>
                          <title><![CDATA[Cabinet Approves <b>Major</b> Infrastructure Project]]></title>
                          <link>https://nationaldaily.in/news/cabinet-approves-infra?utm_source=rss&amp;utm_medium=feed</link>
                          <description><![CDATA[<p>The Union Cabinet has approved a new multi-state expressway connecting key industrial corridors.</p>]]></description>
                          <pubDate>Mon, 05 Oct 2026 10:30:00 GMT</pubDate>
                          <enclosure url="https://nationaldaily.in/images/expressway.jpg" type="image/jpeg" />
                        </item>
                      </channel>
                    </rss>
                    """;

            List<ParsedPulseArticle> articles = feedParser.parse(rssXml);

            assertThat(articles).hasSize(1);
            ParsedPulseArticle article = articles.get(0);
            assertThat(article.getTitle()).isEqualTo("Cabinet Approves Major Infrastructure Project");
            assertThat(article.getSourceUrl()).isEqualTo("https://nationaldaily.in/news/cabinet-approves-infra");
            assertThat(article.getSummary()).isEqualTo("The Union Cabinet has approved a new multi-state expressway connecting key industrial corridors.");
            assertThat(article.getImageUrl()).isEqualTo("https://nationaldaily.in/images/expressway.jpg");
            assertThat(article.getSourceUrlHash()).hasSize(64);
        }

        @Test
        @DisplayName("parse: successfully parses Atom feed with alternate links and ISO-8601 timestamps")
        void parse_AtomSuccess() {
            String atomXml = """
                    <?xml version="1.0" encoding="utf-8"?>
                    <feed xmlns="http://www.w3.org/2005/Atom">
                      <title>Science Journal</title>
                      <entry>
                        <title>Chandrayaan Rover Findings Published in Science</title>
                        <link rel="alternate" href="https://science.org/chandrayaan-findings?ref=frontpage" />
                        <summary>New lunar soil data reveals traces of hydroxyl molecules.</summary>
                        <updated>2026-10-06T14:15:00Z</updated>
                        <link rel="enclosure" type="image/png" href="https://science.org/lunar_surface.png" />
                      </entry>
                    </feed>
                    """;

            List<ParsedPulseArticle> articles = feedParser.parse(atomXml);

            assertThat(articles).hasSize(1);
            ParsedPulseArticle article = articles.get(0);
            assertThat(article.getTitle()).isEqualTo("Chandrayaan Rover Findings Published in Science");
            assertThat(article.getSourceUrl()).isEqualTo("https://science.org/chandrayaan-findings");
            assertThat(article.getSummary()).isEqualTo("New lunar soil data reveals traces of hydroxyl molecules.");
            assertThat(article.getImageUrl()).isEqualTo("https://science.org/lunar_surface.png");
            assertThat(article.getPublishedAt()).isEqualTo(Instant.parse("2026-10-06T14:15:00Z"));
        }

        @Test
        @DisplayName("parse: skips malformed entries lacking link or title gracefully without crashing")
        void parse_MalformedEntriesHandled() {
            String partialXml = """
                    <rss version="2.0">
                      <channel>
                        <item>
                          <!-- Missing link -->
                          <title>Only title</title>
                        </item>
                        <item>
                          <!-- Valid item -->
                          <title>Valid Headline</title>
                          <link>https://news.in/item2</link>
                        </item>
                      </channel>
                    </rss>
                    """;

            List<ParsedPulseArticle> articles = feedParser.parse(partialXml);
            assertThat(articles).hasSize(1);
            assertThat(articles.get(0).getTitle()).isEqualTo("Valid Headline");
        }
    }

    // =========================================================================
    // 2. URL NORMALIZATION & DEDUPLICATION HASH TESTS
    // =========================================================================
    @Nested
    @DisplayName("URL Normalization & Deduplication Tests")
    class UrlDeduplicationTests {

        @Test
        @DisplayName("normalizeUrl: strips tracking parameters and canonicalizes URLs")
        void normalizeUrl_StripsTracking() {
            String raw1 = "https://WWW.News.Com/tech/ai-launch/?utm_source=twitter&utm_medium=social&utm_campaign=launch#comments";
            String raw2 = "https://www.news.com/tech/ai-launch?gclid=12345&fbclid=abcdef";

            String norm1 = PulseUrlNormalizer.normalizeUrl(raw1);
            String norm2 = PulseUrlNormalizer.normalizeUrl(raw2);

            assertThat(norm1).isEqualTo("https://www.news.com/tech/ai-launch");
            assertThat(norm2).isEqualTo("https://www.news.com/tech/ai-launch");

            String hash1 = PulseUrlNormalizer.calculateSha256Hash(norm1);
            String hash2 = PulseUrlNormalizer.calculateSha256Hash(norm2);

            assertThat(hash1).isEqualTo(hash2);
            assertThat(hash1).hasSize(64);
        }
    }

    // =========================================================================
    // 3. SSRF & REDIRECT SECURITY TESTS
    // =========================================================================
    @Nested
    @DisplayName("SSRF and Redirect Protection Tests")
    class SsrfAndRedirectTests {

        @Test
        @DisplayName("fetcher: rejects localhost, loopback and private IP ranges directly")
        void fetcher_RejectsPrivateIps() {
            PulseFeedFetcherImpl fetcher = new PulseFeedFetcherImpl();

            assertThatThrownBy(() -> fetcher.fetchFeedContent("http://127.0.0.1:8080/feed"))
                    .isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> fetcher.fetchFeedContent("http://localhost/rss"))
                    .isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> fetcher.fetchFeedContent("http://192.168.1.10/feed.xml"))
                    .isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> fetcher.fetchFeedContent("http://169.254.169.254/latest/meta-data/"))
                    .isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> fetcher.fetchFeedContent("http://[fc00::1]/feed.xml"))
                    .isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> fetcher.fetchFeedContent("http://[::ffff:127.0.0.1]/feed.xml"))
                    .isInstanceOf(BadRequestException.class);
        }

        @Test
        @DisplayName("fetcher: blocks open redirect attempt targeting private/internal network")
        @SuppressWarnings("unchecked")
        void fetcher_BlocksUnsafeRedirectHop() throws Exception {
            HttpClient mockHttp = mock(HttpClient.class);
            HttpResponse<java.io.InputStream> redirectResp = mock(HttpResponse.class);

            when(redirectResp.statusCode()).thenReturn(302);
            HttpHeaders headers = HttpHeaders.of(Map.of("Location", List.of("http://127.0.0.1/admin-secret")), (k, v) -> true);
            when(redirectResp.headers()).thenReturn(headers);

            when(mockHttp.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                    .thenReturn(redirectResp);

            PulseFeedFetcherImpl fetcher = new PulseFeedFetcherImpl(mockHttp);

            assertThatThrownBy(() -> fetcher.fetchFeedContent("https://legit-site.com/rss"))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("unsafe");
        }
    }

    // =========================================================================
    // 4. CANDIDATE INGESTION WORKFLOW TESTS
    // =========================================================================
    @Nested
    @DisplayName("Candidate Ingestion Workflow Tests")
    class IngestionWorkflowTests {

        @Test
        @DisplayName("ingestAllActiveSources: imports review-only candidates and skips duplicates")
        void ingestAllActiveSources_Success() {
            PulseSource activeSource = PulseSource.builder()
                    .name("Daily Chronicle")
                    .feedUrl("https://chronicle.in/rss.xml")
                    .isActive(true)
                    .build();
            activeSource.setId(10L);

            when(sourceRepository.findByIsActiveTrue()).thenReturn(List.of(activeSource));

            String feedXml = """
                    <rss version="2.0">
                      <channel>
                        <item>
                          <title>Article One</title>
                          <link>https://chronicle.in/art1</link>
                          <description>Summary One</description>
                        </item>
                        <item>
                          <title>Article Two</title>
                          <link>https://chronicle.in/art2</link>
                          <description>Summary Two</description>
                        </item>
                      </channel>
                    </rss>
                    """;
            when(mockFeedFetcher.fetchFeedContent("https://chronicle.in/rss.xml")).thenReturn(feedXml);

            // Mock first article as new, second article as existing duplicate
            when(candidateRepository.existsBySourceUrlHash(anyString()))
                    .thenReturn(false)  // art1 is new
                    .thenReturn(true);  // art2 is duplicate

            PulseIngestionService.IngestionSummary summary = ingestionService.ingestAllActiveSources();

            assertThat(summary.sourcesProcessed()).isEqualTo(1);
            assertThat(summary.candidatesImported()).isEqualTo(1);
            assertThat(summary.duplicatesSkipped()).isEqualTo(1);

            // Verifies candidate is persisted ONLY with PENDING_REVIEW status
            verify(candidateRepository, times(1)).save(argThat(candidate ->
                    candidate.getTitle().equals("Article One")
                            && candidate.getStatus() == PublicationStatus.PENDING_REVIEW));

            // Verifies source lastFetchedAt is updated
            verify(sourceRepository).save(argThat(source -> source.getLastFetchedAt() != null));

            // Verifies PulseItem is NEVER automatically created
            verifyNoInteractions(itemRepository);
        }

        @Test
        @DisplayName("ingestSource: skips inactive source without fetching")
        void ingestSource_SkipsInactive() {
            PulseSource inactive = PulseSource.builder()
                    .name("Paused Source")
                    .feedUrl("https://paused.in/rss")
                    .isActive(false)
                    .build();
            inactive.setId(20L);

            when(sourceRepository.findById(20L)).thenReturn(Optional.of(inactive));

            PulseIngestionService.IngestionSummary summary = ingestionService.ingestSource(20L);

            assertThat(summary.candidatesImported()).isEqualTo(0);
            verify(mockFeedFetcher, never()).fetchFeedContent(anyString());
        }
    }

    // =========================================================================
    // 5. SCHEDULED PUBLICATION & PROMOTION EXPIRY TESTS
    // =========================================================================
    @Nested
    @DisplayName("Lifecycle Automation Tests")
    class LifecycleAutomationTests {

        @Test
        @DisplayName("processScheduledPublications: transitions eligible items to PUBLISHED and logs audit")
        void processScheduledPublications_Success() {
            PulseItem scheduledItem = PulseItem.builder()
                    .title("Ready to publish")
                    .publicationStatus(PublicationStatus.SCHEDULED)
                    .publishedAt(Instant.now().minus(5, ChronoUnit.MINUTES))
                    .build();
            scheduledItem.setId(77L);

            when(itemRepository.findByPublicationStatusAndPublishedAtBefore(eq(PublicationStatus.SCHEDULED), any(Instant.class)))
                    .thenReturn(List.of(scheduledItem));
            when(itemRepository.transitionPublicationStatus(77L, PublicationStatus.SCHEDULED, PublicationStatus.PUBLISHED))
                    .thenReturn(1);

            int published = lifecycleService.processScheduledPublications();

            assertThat(published).isEqualTo(1);
            verify(auditLogRepository).save(argThat(log ->
                    log.getAction().equals("SCHEDULED_PUBLISH")
                            && log.getPulseItem().getId().equals(77L)
                            && log.getAdminEmail().equals("system@pulse.scheduler")));
        }

        @Test
        @DisplayName("processScheduledPublications: handles race condition if concurrently transitioned")
        void processScheduledPublications_ConcurrentRunIgnored() {
            PulseItem scheduledItem = PulseItem.builder()
                    .publicationStatus(PublicationStatus.SCHEDULED)
                    .publishedAt(Instant.now().minus(5, ChronoUnit.MINUTES))
                    .build();
            scheduledItem.setId(78L);

            when(itemRepository.findByPublicationStatusAndPublishedAtBefore(eq(PublicationStatus.SCHEDULED), any(Instant.class)))
                    .thenReturn(List.of(scheduledItem));
            // Transition query returns 0 if another worker already transitioned it
            when(itemRepository.transitionPublicationStatus(78L, PublicationStatus.SCHEDULED, PublicationStatus.PUBLISHED))
                    .thenReturn(0);

            int published = lifecycleService.processScheduledPublications();

            assertThat(published).isEqualTo(0);
            verify(auditLogRepository, never()).save(any());
        }

        @Test
        @DisplayName("processExpiredPromotions: moves expired FEATURED_PULSE to NORMAL_FEED and records audit")
        void processExpiredPromotions_Success() {
            PulseItem expiredFeatured = PulseItem.builder()
                    .title("Featured Window Ended")
                    .placement(PulsePlacement.FEATURED_PULSE)
                    .promotionEndTime(Instant.now().minus(10, ChronoUnit.MINUTES))
                    .build();
            expiredFeatured.setId(99L);

            when(itemRepository.findByPlacementAndPromotionEndTimeBefore(eq(PulsePlacement.FEATURED_PULSE), any(Instant.class)))
                    .thenReturn(List.of(expiredFeatured));
            when(itemRepository.transitionPlacement(99L, PulsePlacement.FEATURED_PULSE, PulsePlacement.NORMAL_FEED))
                    .thenReturn(1);

            int expired = lifecycleService.processExpiredPromotions();

            assertThat(expired).isEqualTo(1);
            verify(auditLogRepository).save(argThat(log ->
                    log.getAction().equals("PROMOTION_EXPIRED")
                            && log.getPulseItem().getId().equals(99L)));
        }
    }

    // =========================================================================
    // 6. RANKING FOUNDATION PREPARATION TESTS
    // =========================================================================
    @Nested
    @DisplayName("Ranking Preparation Foundation Tests")
    class RankingFoundationTests {

        @Test
        @DisplayName("calculateHybridScore: computes deterministic score decaying over time")
        void calculateHybridScore_CalculatesDecayingScore() {
            Instant evaluationTime = Instant.now();

            PulseEngagementMetrics freshMetrics = PulseEngagementMetrics.builder()
                    .likes(50L)
                    .comments(20L)
                    .takes(10L)
                    .featuredPriority(1)
                    .publishedAt(evaluationTime.minus(1, ChronoUnit.HOURS))
                    .build();

            PulseEngagementMetrics olderMetrics = PulseEngagementMetrics.builder()
                    .likes(50L)
                    .comments(20L)
                    .takes(10L)
                    .featuredPriority(1)
                    .publishedAt(evaluationTime.minus(48, ChronoUnit.HOURS))
                    .build();

            double freshScore = rankingCalculator.calculateHybridScore(freshMetrics, evaluationTime);
            double olderScore = rankingCalculator.calculateHybridScore(olderMetrics, evaluationTime);

            assertThat(freshScore).isGreaterThan(olderScore);
            assertThat(freshScore).isPositive();
        }
    }
}
