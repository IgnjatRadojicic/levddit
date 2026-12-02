package com.levi9.reddit.notification.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;

/**
 * Where auth-service is and how long to wait for it.
 *
 * @param url            internal base address, e.g. {@code http://auth-service:8081}; required
 * @param connectTimeout how long to wait for a connection (default 1 s)
 * @param readTimeout    how long to wait for an answer once connected (default 2 s)
 */
@ConfigurationProperties(prefix = "app.auth-service")
public record AuthServiceProperties(URI url, Duration connectTimeout, Duration readTimeout) {
    public AuthServiceProperties {
        Objects.requireNonNull(url, "app.auth-service.url is required (AUTH_SERVICE_URL)");
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(1) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(2) : readTimeout;
    }
}
