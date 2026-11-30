package com.levi9.reddit.community.client;

import com.levi9.reddit.community.exception.PostServiceUnavailableException;
import java.util.Objects;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Asks post-service over its {@code /internal} endpoints. The call carries no token: both services stay inside the
 * private network and the gateway never routes {@code /internal/**} (see docs/production-changes.md).
 *
 * <p>The acting admin's id travels in {@code X-Actor-Id} so post-service can record it as {@code removed_by}. Anything
 * but a 2xx means the removal could not be confirmed, and becomes {@link PostServiceUnavailableException}: the
 * shutdown must not complete while posts of the community might still be visible.
 */
public final class HttpPostServiceClient implements PostServiceClient {
    static final String ACTOR_ID_HEADER = "X-Actor-Id";

    private final RestClient http;

    /** @param http already pointed at post-service ({@code baseUrl}) and with timeouts set */
    public HttpPostServiceClient(RestClient http) {
        this.http = Objects.requireNonNull(http, "http");
    }

    @Override
    public void removePosts(long communityId, long actorId) {
        try {
            http.post().uri("/internal/posts/communities/{communityId}/remove", communityId)
                    .header(ACTOR_ID_HEADER, String.valueOf(actorId))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            throw new PostServiceUnavailableException(e);
        }
    }
}
