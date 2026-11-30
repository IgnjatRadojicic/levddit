package com.levi9.reddit.gateway.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * A logout step that runs before the session is discarded: it sends the session's refresh token to auth-service's
 * revocation endpoint (RFC 7009), so nobody can continue this login from auth-service's side either. auth-service
 * also marks that login's access token as revoked, but the services check access tokens themselves, so one already
 * issued keeps working until it expires (at most 15 minutes), the same as after a ban.
 * <p>
 * Best effort: if auth-service can't be reached, the user is still logged out here, and the refresh token expires on
 * its own (7 days).
 */
class RefreshTokenRevoker implements LogoutHandler {
    private static final Logger log = LoggerFactory.getLogger(RefreshTokenRevoker.class);

    private final OAuth2AuthorizedClientRepository authorizedClients;
    private final RestClient authService;

    RefreshTokenRevoker(OAuth2AuthorizedClientRepository authorizedClients, RestClient authService) {
        this.authorizedClients = authorizedClients;
        this.authService = authService;
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        if (authentication == null) {
            return; // nobody was logged in
        }
        OAuth2AuthorizedClient client = authorizedClients.loadAuthorizedClient(
                OAuthClientConfig.REGISTRATION_ID, authentication, request);
        if (client == null || client.getRefreshToken() == null) {
            return;
        }
        var form = new LinkedMultiValueMap<String, String>();
        form.add("token", client.getRefreshToken().getTokenValue());
        form.add("token_type_hint", "refresh_token");
        try {
            authService.post().uri("/oauth2/revoke")
                    .headers(headers -> clientCredentials(headers, client.getClientRegistration()))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.warn("Could not revoke the refresh token at logout, it expires on its own: {}", e.getMessage());
        }
    }

    /** The same client authentication as the token calls: id and secret, form-encoded first, as OAuth requires. */
    private static void clientCredentials(HttpHeaders headers, ClientRegistration registration) {
        headers.setBasicAuth(URLEncoder.encode(registration.getClientId(), StandardCharsets.UTF_8),
                URLEncoder.encode(registration.getClientSecret(), StandardCharsets.UTF_8));
    }
}
