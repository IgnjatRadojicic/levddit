package com.levi9.reddit.gateway.sitemap;

import com.github.benmanes.caffeine.cache.Ticker;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SitemapCacheTest {
    private final AtomicLong time = new AtomicLong();
    private final Ticker ticker = time::get;

    @Test
    void reusesDocumentsUntilWriteTtlExpiresEvenAfterReads() {
        var cache = new SitemapCache(Duration.ofMinutes(5), 1_000, ticker, Runnable::run);
        var calls = new AtomicInteger();
        assertThat(cache.get("posts:0", () -> "xml" + calls.incrementAndGet())).isEqualTo("xml1");
        time.set(Duration.ofMinutes(4).toNanos());
        assertThat(cache.get("posts:0", () -> "xml" + calls.incrementAndGet())).isEqualTo("xml1");
        time.set(Duration.ofMinutes(5).toNanos());
        assertThat(cache.get("posts:0", () -> "xml" + calls.incrementAndGet())).isEqualTo("xml2");
    }

    @Test
    void evictsBasedOnUtf8BytesRatherThanCharacterCount() {
        var cache = new SitemapCache(Duration.ofMinutes(5), 3, ticker, Runnable::run);
        var calls = new AtomicInteger();
        // Two characters occupy four UTF-8 bytes and cannot fit in the three-byte cache.
        assertThat(cache.get("large", () -> { calls.incrementAndGet(); return "éé"; })).isEqualTo("éé");
        assertThat(cache.get("large", () -> { calls.incrementAndGet(); return "éé"; })).isEqualTo("éé");
        assertThat(calls).hasValue(2);
        assertThat(cache.get("small", () -> "é")).isEqualTo("é");
        assertThat(cache.get("small", () -> "changed")).isEqualTo("é");
    }

    @Test
    void retriesAfterFailure() {
        var cache = new SitemapCache(Duration.ofMinutes(5), 1_000, ticker, Runnable::run);
        assertThatThrownBy(() -> cache.get("index", () -> { throw new IllegalStateException("failed"); }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(cache.get("index", () -> "recovered")).isEqualTo("recovered");
    }

    @Test
    void totalWeightEvictsDocumentsThatIndividuallyFit() {
        var cache = new SitemapCache(Duration.ofMinutes(5), 3, ticker, Runnable::run);
        cache.get("a", () -> "aa");
        cache.get("b", () -> "bb");
        var loads = new AtomicInteger();
        cache.get("a", () -> { loads.incrementAndGet(); return "aa"; });
        cache.get("b", () -> { loads.incrementAndGet(); return "bb"; });
        assertThat(loads.get()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void springBindsDefaultsAndOverridesAndRejectsInvalidConfiguration() {
        var context = new ApplicationContextRunner().withUserConfiguration(SitemapCache.class);
        context.run(c -> assertThat(c).hasSingleBean(SitemapCache.class));
        context.withPropertyValues("app.sitemap.cache.ttl=2m", "app.sitemap.cache.maximum-weight-bytes=10")
                .run(c -> assertThat(c).hasSingleBean(SitemapCache.class));
        context.withPropertyValues("app.sitemap.cache.ttl=0s")
                .run(c -> assertThat(c).hasFailed());
        context.withPropertyValues("app.sitemap.cache.maximum-weight-bytes=0")
                .run(c -> assertThat(c).hasFailed());
    }

    @Test
    void concurrentRequestsShareOneGeneration() throws Exception {
        var cache = new SitemapCache(Duration.ofMinutes(5), 1_000, ticker, Runnable::run);
        var calls = new AtomicInteger();
        var start = new CountDownLatch(1);
        var entered = new CountDownLatch(1);
        var callersReady = new CountDownLatch(8);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(8)) {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                results.add(pool.submit(() -> {
                    if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("start timeout");
                    callersReady.countDown();
                    return cache.get("index", () -> {
                        calls.incrementAndGet();
                        entered.countDown();
                        try {
                            if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("release timeout");
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(e);
                        }
                        return "xml";
                    });
                }));
            }
            start.countDown();
            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(callersReady.await(5, TimeUnit.SECONDS)).isTrue();
            } finally {
                release.countDown();
            }
            for (var result : results) assertThat(result.get(5, TimeUnit.SECONDS)).isEqualTo("xml");
            assertThat(calls).hasValue(1);
        }
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThatThrownBy(() -> new SitemapCache(Duration.ZERO, 1, ticker)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SitemapCache(Duration.ofMinutes(1), 0, ticker)).isInstanceOf(IllegalArgumentException.class);
    }
}
