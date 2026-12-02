package com.levi9.reddit.gateway.sitemap;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SitemapSourceTest {
    private HttpServer server;
    private SitemapSource source;
    private String json;
    private String requested;
    private int status = 200;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requested = exchange.getRequestURI().toString();
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (var body = exchange.getResponseBody()) { body.write(bytes); }
        });
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        source = new SitemapSource(base, base, base);
    }

    @AfterEach
    void stop() { server.stop(0); }

    @Test
    void readsBoundedServicePage() {
        json = "{\"entries\":[\"42\"],\"totalPages\":2}";
        assertThat(source.page(SitemapSource.Kind.POSTS, 1).entries()).containsExactly("42");
        assertThat(requested).isEqualTo("/api/posts/sitemap/entries?page=1&size=1000");
    }

    @Test
    void propagatesUpstreamFailure() {
        json = "unavailable";
        status = 503;
        assertThatThrownBy(() -> source.page(SitemapSource.Kind.USERS, 0)).isInstanceOf(RestClientException.class);
        assertThatThrownBy(() -> source.count(SitemapSource.Kind.USERS)).isInstanceOf(RestClientException.class);
    }

    @Test
    void readsCountsWithoutFetchingIdentifiers() {
        for (var kind : SitemapSource.Kind.values()) {
            json = "{\"count\":1001}";
            assertThat(source.count(kind)).isEqualTo(1001);
            assertThat(requested).isEqualTo("/api/" + kind.path + "/sitemap/count");
        }
        json = "{\"count\":0}";
        assertThat(source.count(SitemapSource.Kind.POSTS)).isZero();
        json = "{\"count\":9223372036854775807}";
        assertThat(source.count(SitemapSource.Kind.POSTS)).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    void refusesInvalidCounts() {
        for (String invalid : new String[]{"{}", "null", "[]", "{\"count\":null}", "{\"count\":-1}",
                "{\"count\":1.5}", "{\"count\":\"1\"}", "{\"count\":9223372036854775808}", "invalid"}) {
            json = invalid;
            assertThatThrownBy(() -> source.count(SitemapSource.Kind.POSTS)).isInstanceOf(RestClientException.class);
        }
    }

    @Test
    void refusesMalformedMetadataInsteadOfOmittingContent() {
        for (String invalid : new String[]{"{\"entries\":[]}", "{\"entries\":[],\"totalPages\":-1}",
                "{\"entries\":[],\"totalPages\":1}", "{\"entries\":[\"42\"],\"totalPages\":0}"}) {
            json = invalid;
            assertThatThrownBy(() -> source.page(SitemapSource.Kind.USERS, 0)).isInstanceOf(RestClientException.class);
        }
    }
}
