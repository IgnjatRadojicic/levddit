package com.levi9.reddit.gateway.sitemap;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Supplier;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.boot.convert.DurationStyle;

/** Per-instance cache of generated public XML, never HTTP responses or session data. */
@Component
class SitemapCache {
    private final Cache<String, String> documents;

    @Autowired
    SitemapCache(@Value("${app.sitemap.cache.ttl:5m}") String ttl,
                 @Value("${app.sitemap.cache.maximum-weight-bytes:20971520}") long maximumWeightBytes) {
        this(DurationStyle.detectAndParse(ttl), maximumWeightBytes, Ticker.systemTicker());
    }

    SitemapCache(Duration ttl, long maximumWeightBytes, Ticker ticker) {
        this(ttl, maximumWeightBytes, ticker, ForkJoinPool.commonPool());
    }

    SitemapCache(Duration ttl, long maximumWeightBytes, Ticker ticker, Executor executor) {
        if (ttl == null || ttl.isZero() || ttl.isNegative() || maximumWeightBytes <= 0) {
            throw new IllegalArgumentException("Sitemap cache TTL and maximum weight must be positive");
        }
        documents = Caffeine.newBuilder()
                .maximumWeight(maximumWeightBytes)
                .weigher((String key, String xml) -> xml.getBytes(StandardCharsets.UTF_8).length)
                .expireAfterWrite(ttl)
                .ticker(ticker)
                .executor(executor)
                .build();
    }

    String get(String identity, Supplier<String> generate) {
        // Caffeine computes one value per key at a time and does not retain failures.
        return documents.get(identity, ignored -> generate.get());
    }
}
