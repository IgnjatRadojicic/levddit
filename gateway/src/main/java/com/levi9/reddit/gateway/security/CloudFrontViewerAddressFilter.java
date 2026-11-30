package com.levi9.reddit.gateway.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.regex.Pattern;

/**
 * CloudFront puts the viewer's IP and source port in {@code CloudFront-Viewer-Address}. The ALB in front of the
 * gateway appends its own address to {@code X-Forwarded-For}, so without this filter every user behind one CloudFront
 * edge would share a login rate limit.
 * <p>
 * Only a trusted proxy may supply the header: the same {@code trusted-proxies} pattern the gateway uses for
 * {@code X-Forwarded-For} decides. CloudFront overwrites any viewer-supplied value, so once the request has been
 * through the CDN the value cannot be chosen by the client.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class CloudFrontViewerAddressFilter extends OncePerRequestFilter {
    static final String HEADER = "CloudFront-Viewer-Address";

    private final Pattern trustedProxies;

    CloudFrontViewerAddressFilter(
            @Value("${spring.cloud.gateway.server.webmvc.trusted-proxies:}") String trustedProxies) {
        this.trustedProxies = Pattern.compile(trustedProxies);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String remoteAddress = request.getRemoteAddr();
        String viewer = remoteAddress != null && trustedProxies.matcher(remoteAddress).matches()
                ? viewerAddress(request.getHeader(HEADER))
                : null;
        // The gateway's X-Forwarded-For filter sees this address as the (untrusted) client and sends only it on.
        chain.doFilter(viewer == null ? request : new ViewerAddressRequest(request, viewer), response);
    }

    /**
     * CloudFront sends {@code address:port}, with IPv6 addresses in brackets: {@code [2001:db8::1]:443}. Forwarded
     * headers carry a bare address, so drop the port.
     */
    static String viewerAddress(String header) {
        if (header == null) {
            return null;
        }
        String value = header.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.startsWith("[")) {
            int close = value.indexOf(']');
            return close > 1 ? value.substring(1, close) : null;
        }
        int firstColon = value.indexOf(':');
        int lastColon = value.lastIndexOf(':');
        if (firstColon < 0) {
            return value; // no port
        }
        if (firstColon == lastColon) {
            return value.substring(0, firstColon); // IPv4:port
        }
        return value; // IPv6 without brackets has no port to strip
    }

    private static final class ViewerAddressRequest extends HttpServletRequestWrapper {
        private final String address;

        private ViewerAddressRequest(HttpServletRequest request, String address) {
            super(request);
            this.address = address;
        }

        @Override
        public String getRemoteAddr() {
            return address;
        }

        @Override
        public String getRemoteHost() {
            return address;
        }
    }
}
