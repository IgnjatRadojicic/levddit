package com.levi9.reddit.gateway.sitemap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/** Reads only the public identifiers needed for a sitemap, directly from each service. */
@Component
class SitemapSource {
    private final RestClient http;
    private final String users;
    private final String communities;
    private final String posts;

    SitemapSource(@Value("${AUTH_SERVICE_URL:http://localhost:8081}") String users,
                  @Value("${COMMUNITY_SERVICE_URL:http://localhost:8082}") String communities,
                  @Value("${POST_SERVICE_URL:http://localhost:8083}") String posts) {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var requests = new JdkClientHttpRequestFactory(client);
        requests.setReadTimeout(Duration.ofSeconds(5));
        this.http = RestClient.builder().requestFactory(requests).build();
        this.users = users;
        this.communities = communities;
        this.posts = posts;
    }

    Page page(Kind kind, int page) {
        String base = switch (kind) {
            case USERS -> users;
            case COMMUNITIES -> communities;
            case POSTS -> posts;
        };
        Page result = http.get().uri(base + "/api/" + kind.path + "/sitemap/entries?page={page}&size=1000", page)
                .retrieve().body(Page.class);
        if (result == null || result.entries() == null || result.totalPages() == null || result.totalPages() < 0
                || (result.totalPages() == 0 && !result.entries().isEmpty())
                || (page == 0 && result.totalPages() > 0 && result.entries().isEmpty())
                || result.entries().size() > 1000 || result.entries().stream().anyMatch(s -> s == null || s.isBlank())) {
            throw new RestClientException("Invalid sitemap response from " + kind.path);
        }
        return result;
    }

    enum Kind {
        POSTS("posts", "/posts/"), COMMUNITIES("communities", "/l/"), USERS("users", "/u/");

        final String path;
        final String urlPrefix;

        Kind(String path, String urlPrefix) {
            this.path = path;
            this.urlPrefix = urlPrefix;
        }
    }

    record Page(List<String> entries, Integer totalPages) { }
}
