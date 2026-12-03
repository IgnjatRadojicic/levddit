package com.levi9.reddit.notification.client;

import java.util.Objects;
import java.util.Optional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Asks auth-service over {@code GET /internal/users/{id}} (or {@code /internal/pending-registrations/{id}} for a
 * sign-up's code): 200 with username and email, 404 if missing, deleted or expired.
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
        return find("/internal/users/{id}", userId, "user");
    }

    @Override
    public Optional<Recipient> findRegistration(long registrationId) {
        return find("/internal/pending-registrations/{id}", registrationId, "registration");
    }

    private Optional<Recipient> find(String path, long id, String what) {
        InternalUser user;
        try {
            user = http.get().uri(path, id)
                    .retrieve()
                    .body(InternalUser.class); // any 2xx; 4xx and 5xx throw
        } catch (HttpClientErrorException.NotFound e) { // before the general catch: a 404 is a RestClientException too
            return Optional.empty();
        } catch (RestClientException e) {
            throw new AuthServiceUnavailableException(e);
        }
        if (user == null || user.email() == null || user.email().isBlank()) {
            throw new AuthServiceUnavailableException(
                    new IllegalStateException("auth-service answered without an address for " + what + " " + id));
        }
        return Optional.of(new Recipient(user.username(), user.email()));
    }

    /** The body of both lookups ({@code InternalUserDTO} and {@code InternalRegistrationDTO} in auth-service). */
    private record InternalUser(Long id, String username, String email) {
    }
}
