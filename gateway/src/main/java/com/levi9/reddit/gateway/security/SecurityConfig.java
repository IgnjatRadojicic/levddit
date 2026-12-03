package com.levi9.reddit.gateway.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

/**
 * The gateway as a BFF: the browser holds only this session cookie, and the gateway attaches the user's access token
 * to API calls ({@code TokenRelay} in application.yml).
 * <p>
 * Admin paths are concealed at the gateway using the access token that will be relayed.
 * Services still independently decide who may call what; other routes retain their existing behavior.
 */
@Configuration(proxyBeanMethods = false)
@PropertySource("classpath:admin-api.properties")
class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ClientRegistrationRepository registrations,
                                            OAuthProperties oauth, JsonMapper json,
                                            OAuth2AuthorizedClientManager clients, JwtDecoder adminAccessTokenDecoder,
                                            RefreshTokenRevoker refreshTokenRevoker, @Value("${app.admin-api-prefix}") String prefix) throws Exception {
        PathPatternRequestMatcher.Builder path = PathPatternRequestMatcher.withDefaults();
        var csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
        http
                .addFilterAfter(new AdminMaskingFilter(clients, adminAccessTokenDecoder, csrfTokens, prefix), CsrfFilter.class)
                // Auth-service checks its own session CSRF token for these browser-facing endpoints, so they do not
                // also need the gateway's XSRF-TOKEN cookie/header pair.
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokens)
                        .ignoringRequestMatchers(
                                path.matcher(HttpMethod.POST, "/api/auth/login"),
                                path.matcher(HttpMethod.POST, "/api/auth/register"),
                                path.matcher(HttpMethod.POST, "/api/auth/verify-email"),
                                path.matcher(HttpMethod.POST, "/api/auth/resend-verification")))
                // spa() only writes the XSRF-TOKEN cookie once something reads the token; this reads it on every request.
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                // A failed code exchange (auth-service refused: the account was deleted or banned, or the password
                // changed since that login) lands on the React login page, which says "please log in again".
                .oauth2Login(login -> login
                        .defaultSuccessUrl("/", true)
                        .failureUrl("/signin?error=session-ended"))
                // Revoke first: added steps run before Spring discards the session that holds the token.
                .logout(logout -> logout
                        .addLogoutHandler(refreshTokenRevoker)
                        .logoutSuccessHandler(new LogoutResponses(registrations, oauth, json)))
                // An API for a single-page app: "not logged in" is a 401 the page handles, never a redirect.
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .authorizeHttpRequests(auth -> auth
                        // Public pages ask about the session too; no session is a normal 204 response.
                        .requestMatchers(HttpMethod.GET, "/api/me").permitAll()
                        .anyRequest().permitAll());
        return http.build();
    }

    /** Loads the CSRF token on every request, so the cookie is (re)written and the page can always read it. */
    private static final class CsrfCookieFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            if (token != null) {
                token.getToken();
            }
            chain.doFilter(request, response);
        }
    }
}
