package com.levi9.reddit.community.client;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;

import com.levi9.reddit.community.exception.PostServiceUnavailableException;
import java.net.ConnectException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** The HTTP side of the shutdown call: URL, admin id header, and how failures map to a 503. */
class HttpPostServiceClientTest {
    private static final String BASE = "http://post-service:8083";

    private MockRestServiceServer server;
    private HttpPostServiceClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HttpPostServiceClient(builder.build());
    }

    @AfterEach
    void everyExpectedCallWasMade() {
        server.verify();
    }

    @Test
    void removePosts_sendsTheAdminIdAndAcceptsNoContent() {
        server.expect(requestTo(BASE + "/internal/posts/communities/7/remove"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpPostServiceClient.ACTOR_ID_HEADER, "42"))
                .andRespond(withNoContent());

        client.removePosts(7L, 42L);
    }

    @Test
    void removePosts_serverError_becomesUnavailable() {
        server.expect(requestTo(BASE + "/internal/posts/communities/7/remove"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.removePosts(7L, 42L))
                .isInstanceOf(PostServiceUnavailableException.class)
                .hasCauseInstanceOf(Exception.class);
    }

    @Test
    void removePosts_connectionRefused_becomesUnavailable() {
        server.expect(requestTo(BASE + "/internal/posts/communities/7/remove"))
                .andRespond(withException(new ConnectException("post-service:8083 refused")));

        assertThatThrownBy(() -> client.removePosts(7L, 42L))
                .isInstanceOf(PostServiceUnavailableException.class)
                .hasMessageNotContaining("post-service:8083");
    }
}
