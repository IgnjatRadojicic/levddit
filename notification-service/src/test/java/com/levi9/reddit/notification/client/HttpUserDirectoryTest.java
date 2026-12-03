package com.levi9.reddit.notification.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * The address lookup's HTTP side: the right URL, and how each answer from auth-service is read. Only a 404 means
 * "nobody to email"; every other failure must be retryable. No network: {@link MockRestServiceServer} answers in place
 * of auth-service.
 */
class HttpUserDirectoryTest {
    private static final String BASE = "http://auth-service:8081";
    private static final String URL = BASE + "/internal/users/42";

    private MockRestServiceServer server;
    private HttpUserDirectory directory;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        directory = new HttpUserDirectory(builder.build());
    }

    @AfterEach
    void everyExpectedCallWasMade() {
        server.verify();
    }

    @Test
    void ok_returnsTheRecipient() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":42,"username":"marko","email":"marko@example.test"}""", MediaType.APPLICATION_JSON));

        assertThat(directory.findForEmail(42)).contains(new Recipient("marko", "marko@example.test"));
    }

    @Test
    void pendingRegistration_isLookedUpAtItsOwnPath() {
        server.expect(requestTo(BASE + "/internal/pending-registrations/7"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":7,"username":"ana","email":"ana@example.test"}""", MediaType.APPLICATION_JSON));

        assertThat(directory.findRegistration(7)).contains(new Recipient("ana", "ana@example.test"));
    }

    @Test
    void pendingRegistrationGone_isEmpty() {
        server.expect(requestTo(BASE + "/internal/pending-registrations/7")).andRespond(withResourceNotFound());

        assertThat(directory.findRegistration(7)).isEmpty();
    }

    @Test
    void notFound_isEmpty() {
        server.expect(requestTo(URL)).andRespond(withResourceNotFound());

        assertThat(directory.findForEmail(42)).isEmpty();
    }

    @Test
    void serverError_isUnavailable() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> directory.findForEmail(42)).isInstanceOf(AuthServiceUnavailableException.class);
    }

    @Test
    void connectionRefused_isUnavailable() {
        server.expect(requestTo(URL)).andRespond(withException(new ConnectException("refused")));

        assertThatThrownBy(() -> directory.findForEmail(42)).isInstanceOf(AuthServiceUnavailableException.class);
    }

    @Test
    void timeout_isUnavailable() {
        server.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException("read timed out")));

        assertThatThrownBy(() -> directory.findForEmail(42)).isInstanceOf(AuthServiceUnavailableException.class);
    }

    @Test
    void okWithoutAnAddress_isUnavailableNotEmpty() {
        server.expect(requestTo(URL)).andRespond(withSuccess("""
                {"id":42,"username":"marko"}""", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> directory.findForEmail(42)).isInstanceOf(AuthServiceUnavailableException.class);
    }
}
