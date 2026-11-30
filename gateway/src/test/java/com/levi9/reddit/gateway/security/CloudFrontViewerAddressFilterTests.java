package com.levi9.reddit.gateway.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class CloudFrontViewerAddressFilterTests {
    private static final String ALB = "172.31.10.5";
    private final CloudFrontViewerAddressFilter filter = new CloudFrontViewerAddressFilter("172\\.31\\..*");

    @Test
    void aTrustedProxyCanProvideTheViewerAddress() throws Exception {
        assertThat(remoteAddressSeenBy(ALB, "203.0.113.7:54321")).isEqualTo("203.0.113.7");
    }

    @Test
    void aTrustedProxyCanProvideAnIpv6ViewerAddress() throws Exception {
        assertThat(remoteAddressSeenBy(ALB, "[2001:db8::1]:443")).isEqualTo("2001:db8::1");
    }

    @Test
    void theHeaderIsIgnoredFromAnUntrustedPeer() throws Exception {
        assertThat(remoteAddressSeenBy("198.51.100.9", "203.0.113.7:54321")).isEqualTo("198.51.100.9");
    }

    @Test
    void aRequestWithoutTheHeaderIsUnchanged() throws Exception {
        assertThat(remoteAddressSeenBy(ALB, null)).isEqualTo(ALB);
    }

    @Test
    void anEmptyOrMalformedHeaderIsIgnored() throws Exception {
        assertThat(remoteAddressSeenBy(ALB, "  ")).isEqualTo(ALB);
        assertThat(remoteAddressSeenBy(ALB, "[broken")).isEqualTo(ALB);
    }

    @Test
    void theParserKeepsABareAddressAndDropsAnIpv4Port() {
        assertThat(CloudFrontViewerAddressFilter.viewerAddress("198.51.100.10")).isEqualTo("198.51.100.10");
        assertThat(CloudFrontViewerAddressFilter.viewerAddress("198.51.100.10:46532")).isEqualTo("198.51.100.10");
        assertThat(CloudFrontViewerAddressFilter.viewerAddress("2001:db8::1")).isEqualTo("2001:db8::1");
        assertThat(CloudFrontViewerAddressFilter.viewerAddress(null)).isNull();
    }

    private String remoteAddressSeenBy(String remoteAddress, String viewerHeader) throws Exception {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddress);
        if (viewerHeader != null) {
            request.addHeader(CloudFrontViewerAddressFilter.HEADER, viewerHeader);
        }
        var seen = new AtomicReference<String>();
        FilterChain chain = (req, res) -> seen.set(req.getRemoteAddr());
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return seen.get();
    }
}
