package com.levi9.reddit.gateway.controller;

import com.levi9.reddit.gateway.security.AdminMaskingFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

/** Issues access only after AdminMaskingFilter validates the session's relayed access token. */
@RestController
class AdminUiController {
    private static final long LIFETIME_SECONDS = 300;
    private static final Logger log = LoggerFactory.getLogger(AdminUiController.class);
    private final String origin;
    private final String keyId;
    private final String privateKey;
    private final boolean development;

    AdminUiController(@Value("${app.admin-cdn.origin:${app.oauth.public-url}}") String origin,
                      @Value("${app.admin-cdn.key-pair-id:}") String keyId,
                      @Value("${app.admin-cdn.private-key:}") String privateKey,
                      Environment environment) {
        this.origin = origin.replaceAll("/$", "");
        this.keyId = keyId;
        this.privateKey = privateKey;
        this.development = environment.matchesProfiles("dev");
    }

    @GetMapping({"/admin", "/admin/", "/admin/users", "/admin/communities", "/admin/posts"})
    ResponseEntity<Void> enter(HttpServletRequest request, HttpServletResponse response) {
        if (!checked(request)) return ResponseEntity.notFound().build();
        if (!issue(response)) return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).build();
        String suffix = request.getRequestURI().substring("/admin".length());
        String target = "/admin-app/" + (suffix.startsWith("/") ? suffix.substring(1) : suffix);
        if (request.getQueryString() != null) target += "?" + request.getQueryString();
        return ResponseEntity.status(302).cacheControl(CacheControl.noStore()).location(URI.create(target)).build();
    }

    @PostMapping("/admin/access")
    ResponseEntity<Map<String, Long>> renew(HttpServletRequest request, HttpServletResponse response) {
        if (!checked(request)) return ResponseEntity.notFound().build();
        long expiry = Instant.now().getEpochSecond() + LIFETIME_SECONDS;
        if (!issue(response, expiry)) return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("expiresAt", expiry * 1000));
    }

    private boolean checked(HttpServletRequest request) {
        return request.getAttribute(AdminMaskingFilter.CHECKED_TOKEN) instanceof String;
    }

    private boolean issue(HttpServletResponse response) {
        return issue(response, Instant.now().getEpochSecond() + LIFETIME_SECONDS);
    }

    private boolean issue(HttpServletResponse response, long expiry) {
        // Local development serves files through the gateway, which checks ADMIN on each request.
        if (development) return true;
        try {
            URI base = URI.create(origin);
            if (!"https".equals(base.getScheme()) || base.getHost() == null || base.getUserInfo() != null
                    || base.getRawQuery() != null || base.getRawFragment() != null
                    || (base.getPath() != null && !base.getPath().isEmpty()) || !keyId.matches("[A-Za-z0-9]+")) {
                log.error("Admin CDN signing configuration has an invalid origin or key ID");
                return false;
            }
            String policy = "{\"Statement\":[{\"Resource\":\"" + origin + "/admin-app/*\",\"Condition\":{\"DateLessThan\":{\"AWS:EpochTime\":" + expiry + "}}}]}";
            byte[] bytes = policy.getBytes(StandardCharsets.UTF_8);
            String pem = privateKey.replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "").replaceAll("\\s", "");
            PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
            // CloudFront's default algorithm is RSA-SHA1 when CloudFront-Hash-Algorithm is absent.
            Signature signer = Signature.getInstance("SHA1withRSA");
            signer.initSign(key);
            signer.update(bytes);
            String signature = cloudFrontBase64(signer.sign());
            cookie(response, "CloudFront-Policy", cloudFrontBase64(bytes));
            cookie(response, "CloudFront-Signature", signature);
            cookie(response, "CloudFront-Key-Pair-Id", keyId);
            return true;
        } catch (Exception failure) {
            // No exception message or stack trace: malformed key content must not reach logs.
            log.error("Could not sign admin CDN access; check the private key configuration");
            return false;
        }
    }

    private static String cloudFrontBase64(byte[] value) {
        return Base64.getEncoder().encodeToString(value).replace('+', '-').replace('=', '_').replace('/', '~');
    }

    private static void cookie(HttpServletResponse response, String name, String value) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(name, value).path("/admin-app/")
                .secure(true).httpOnly(true).sameSite("Lax").build().toString());
    }
}
