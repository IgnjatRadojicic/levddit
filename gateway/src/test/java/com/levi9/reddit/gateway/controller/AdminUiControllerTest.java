package com.levi9.reddit.gateway.controller;

import com.levi9.reddit.gateway.security.AdminMaskingFilter;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class AdminUiControllerTest {
    @Test
    void issuesSignedRestrictedPolicyAndFiveMinuteExpiry() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var keys = generator.generateKeyPair();
        String pem = "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder(64, new byte[]{'\n'})
                .encodeToString(keys.getPrivate().getEncoded()) + "\n-----END PRIVATE KEY-----";
        var controller = new AdminUiController("https://example.test", "K123", pem, new MockEnvironment());
        var request = new MockHttpServletRequest();
        request.setAttribute(AdminMaskingFilter.CHECKED_TOKEN, "verified");
        var response = new MockHttpServletResponse();
        long before = Instant.now().getEpochSecond();
        var result = controller.renew(request, response);
        assertThat(result.getStatusCode().value()).isEqualTo(200);
        long expiry = result.getBody().get("expiresAt") / 1000;
        assertThat(expiry).isBetween(before + 300, Instant.now().getEpochSecond() + 300);
        var headers = response.getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(headers).hasSize(3).allSatisfy(header -> {
            assertThat(header).contains("Path=/admin-app/", "Secure", "HttpOnly", "SameSite=Lax");
            assertThat(header).doesNotContain("Domain=");
        });
        Map<String, String> cookies = headers.stream().map(header -> header.substring(0, header.indexOf(';')).split("=", 2))
                .collect(Collectors.toMap(parts -> parts[0], parts -> parts[1]));
        assertThat(cookies.get("CloudFront-Key-Pair-Id")).isEqualTo("K123");
        byte[] policy = decode(cookies.get("CloudFront-Policy"));
        assertThat(new String(policy, StandardCharsets.UTF_8))
                .isEqualTo("{\"Statement\":[{\"Resource\":\"https://example.test/admin-app/*\",\"Condition\":{\"DateLessThan\":{\"AWS:EpochTime\":" + expiry + "}}}]}");
        var verifier = Signature.getInstance("SHA1withRSA");
        verifier.initVerify(keys.getPublic());
        verifier.update(policy);
        assertThat(verifier.verify(decode(cookies.get("CloudFront-Signature")))).isTrue();
    }

    @Test
    void missingOrInvalidConfigurationFailsClosed() {
        var request = new MockHttpServletRequest();
        request.setAttribute(AdminMaskingFilter.CHECKED_TOKEN, "verified");
        for (String origin : new String[]{"http://example.test", "https://example.test"}) {
            var controller = new AdminUiController(origin, "K123", "invalid", new MockEnvironment());
            var response = new MockHttpServletResponse();
            assertThat(controller.renew(request, response).getStatusCode().value()).isEqualTo(503);
            assertThat(response.getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
        }
    }

    private static byte[] decode(String value) {
        return Base64.getDecoder().decode(value.replace('-', '+').replace('_', '=').replace('~', '/'));
    }
}
