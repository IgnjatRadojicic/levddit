package com.levi9.reddit.community.client;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where post-service is and how long to wait for it.
 *
 * @param url            internal base address, e.g. {@code http://post-service:8083}; required
 * @param connectTimeout how long to wait for a connection (default 1 s)
 * @param readTimeout    how long to wait for an answer once connected (default 2 s)
 */
@ConfigurationProperties(prefix = "app.post-service")
public record PostServiceProperties(URI url, Duration connectTimeout, Duration readTimeout) {

    public PostServiceProperties {
        Objects.requireNonNull(url, "app.post-service.url is required (POST_SERVICE_URL)");
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(1) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(2) : readTimeout;
    }
}
