package com.levi9.reddit.notification.client;

import java.util.Objects;
import java.util.Optional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Asks auth-service over {@code GET /internal/users/{id}}: 200 with username and email, 404 if missing or deleted.
 * Anything else (connection refused, timeout, a 5xx, a 200 without an address) means the question could not be
 * answered and becomes {@link AuthServiceUnavailableException}, which the listener lets through so SQS retries. It is
 * never read as "no such user": that would drop the email for good.
 */
public final class HttpUserDirectory implements UserDirectory {
    private final RestClient http;

    /** @param http already pointed at auth-service ({@code baseUrl}) and with timeouts set */
    public HttpUserDirectory(RestClient http) {
        this.http = Objects.requireNonNull(http, "http");
    }

    @Override
    public Optional<Recipient> findForEmail(long userId) {
        InternalUser user;
        try {
            user = http.get().uri("/internal/users/{id}", userId)
                    .retrieve()
                    .body(InternalUser.class); // any 2xx; 4xx and 5xx throw
        } catch (HttpClientErrorException.NotFound e) { // before the general catch: a 404 is a RestClientException too
            return Optional.empty();
        } catch (RestClientException e) {
            throw new AuthServiceUnavailableException(e);
        }
        if (user == null || user.email() == null || user.email().isBlank()) {
            throw new AuthServiceUnavailableException(
                    new IllegalStateException("auth-service answered without an address for user " + userId));
        }
        return Optional.of(new Recipient(user.username(), user.email()));
    }

    /** The body of {@code GET /internal/users/{id}} ({@code InternalUserDTO} in auth-service). */
    private record InternalUser(Long id, String username, String email) {
    }
}
