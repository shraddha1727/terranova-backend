package com.terranova.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Keeps the Render free-tier instance awake.
 *
 * Render spins a free web service down after 15 minutes without inbound traffic, and
 * the next request then waits ~1 minute for a cold start. This pings the service's own
 * public URL every 10 minutes (by default). The request leaves the container and comes
 * back in through Render's proxy, so it counts as inbound traffic.
 *
 * The URL comes from app.keepalive.url, which defaults to RENDER_EXTERNAL_URL — Render
 * sets that on every web service — so on Render it works with no configuration and
 * locally (no URL) it does nothing.
 *
 * A running instance can only keep itself awake; it cannot wake itself once asleep
 * (e.g. right after a redeploy that nobody visits). The GitHub Actions workflow in
 * .github/workflows/keep-alive.yml covers that from outside.
 */
@Component
public class KeepAliveScheduler {

    private static final Logger log = LoggerFactory.getLogger(KeepAliveScheduler.class);

    private final String pingUrl;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public KeepAliveScheduler(@Value("${app.keepalive.url:}") String baseUrl) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        this.pingUrl = base.isEmpty() ? null : base + "/api/public/ping";
        if (pingUrl == null) {
            log.info("Keep-alive disabled (no app.keepalive.url / RENDER_EXTERNAL_URL)");
        } else {
            log.info("Keep-alive enabled: pinging {}", pingUrl);
        }
    }

    @Scheduled(fixedDelayString = "${app.keepalive.interval-ms:600000}",
               initialDelayString = "${app.keepalive.initial-delay-ms:60000}")
    public void ping() {
        if (pingUrl == null) {
            return;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(pingUrl))
                    .timeout(Duration.ofSeconds(30))
                    .header("User-Agent", "terranova-keepalive")
                    .GET()
                    .build();
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 400) {
                log.warn("Keep-alive ping returned HTTP {}", response.statusCode());
            } else {
                log.debug("Keep-alive ping ok ({})", response.statusCode());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // never let a failed ping take anything else down; the next run retries
            log.warn("Keep-alive ping failed: {}", e.getMessage());
        }
    }
}
