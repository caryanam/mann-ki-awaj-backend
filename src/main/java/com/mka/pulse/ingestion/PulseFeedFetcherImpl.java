package com.mka.pulse.ingestion;

import com.mka.exception.BadRequestException;
import com.mka.util.UrlSecurityValidator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

@Slf4j
@Component
public class PulseFeedFetcherImpl implements PulseFeedFetcher {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);
    private static final int MAX_REDIRECT_HOPS = 3;
    private static final int MAX_RESPONSE_BYTES = 5 * 1024 * 1024; // 5 MB

    private final HttpClient httpClient;

    public PulseFeedFetcherImpl() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER) // Enforce manual redirect validation against SSRF
                .build();
    }

    public PulseFeedFetcherImpl(HttpClient httpClient) {
        this.httpClient = httpClient;
    }

    @Override
    public String fetchFeedContent(String feedUrl) {
        String currentUrl = UrlSecurityValidator.validateUrl(feedUrl);
        int hops = 0;

        while (hops <= MAX_REDIRECT_HOPS) {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(currentUrl))
                        .timeout(READ_TIMEOUT)
                        .header("User-Agent", "AwaajPulse/1.0 (+https://awaaj.in; news-bot)")
                        .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
                        .GET()
                        .build();

                HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
                int statusCode = response.statusCode();

                // Handle Redirects with SSRF validation on every hop
                if (statusCode == 301 || statusCode == 302 || statusCode == 303 || statusCode == 307 || statusCode == 308) {
                    Optional<String> locationHeader = response.headers().firstValue("Location");
                    if (locationHeader.isEmpty()) {
                        throw new BadRequestException("Feed redirect returned without Location header: " + currentUrl);
                    }

                    URI currentUri = URI.create(currentUrl);
                    URI redirectUri = currentUri.resolve(locationHeader.get().trim());
                    String nextUrl = redirectUri.toString();

                    // Re-validate target redirect destination
                    currentUrl = UrlSecurityValidator.validateUrl(nextUrl);
                    hops++;
                    log.debug("Following safe redirect (hop {}): {}", hops, currentUrl);
                    continue;
                }

                if (statusCode < 200 || statusCode >= 300) {
                    throw new BadRequestException("Feed server returned error HTTP " + statusCode + " for " + currentUrl);
                }

                // Bounded stream reader
                try (InputStream in = response.body();
                     ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int bytesRead;
                    int totalRead = 0;
                    while ((bytesRead = in.read(buffer)) != -1) {
                        totalRead += bytesRead;
                        if (totalRead > MAX_RESPONSE_BYTES) {
                            throw new BadRequestException("Feed response exceeds maximum permitted size of 5 MB");
                        }
                        out.write(buffer, 0, bytesRead);
                    }
                    return out.toString(StandardCharsets.UTF_8);
                }

            } catch (BadRequestException e) {
                throw e;
            } catch (Exception e) {
                log.warn("Failed to fetch feed from {}: {}", currentUrl, e.getMessage());
                throw new BadRequestException("Failed to fetch feed content: " + e.getMessage());
            }
        }

        throw new BadRequestException("Feed exceeded maximum redirect limit of " + MAX_REDIRECT_HOPS + " hops");
    }
}
