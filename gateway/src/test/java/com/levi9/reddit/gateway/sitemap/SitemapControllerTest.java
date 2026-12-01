package com.levi9.reddit.gateway.sitemap;

import com.levi9.reddit.gateway.security.OAuthProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.ResourceAccessException;
import org.w3c.dom.Document;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SitemapControllerTest {
    private SitemapSource source;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        source = mock(SitemapSource.class);
        mvc = MockMvcBuilders.standaloneSetup(new SitemapController(
                new OAuthProperties("https://example.test/", "http://auth", "secret"), source,
                new SitemapCache(Duration.ofMinutes(5), 20 * 1024 * 1024, com.github.benmanes.caffeine.cache.Ticker.systemTicker()))).build();
    }

    @Test
    void indexIncludesEveryPageAndUsesConfiguredOrigin() throws Exception {
        when(source.page(SitemapSource.Kind.POSTS, 0)).thenReturn(new SitemapSource.Page(List.of("1"), 2));
        when(source.page(SitemapSource.Kind.COMMUNITIES, 0)).thenReturn(new SitemapSource.Page(List.of("a"), 1));
        when(source.page(SitemapSource.Kind.USERS, 0)).thenReturn(new SitemapSource.Page(List.of(), 0));
        String body = mvc.perform(get("/sitemap.xml").header("Host", "evil.test"))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();
        Document doc = parse(body);
        assertThat(doc.getDocumentElement().getLocalName()).isEqualTo("sitemapindex");
        assertThat(locations(doc)).containsExactly("https://example.test/sitemap-pages.xml",
                "https://example.test/sitemap-posts-0.xml", "https://example.test/sitemap-posts-1.xml",
                "https://example.test/sitemap-communities-0.xml");
    }

    @Test
    void entryPathsAndXmlEscapeSpecialCharacters() throws Exception {
        when(source.page(SitemapSource.Kind.USERS, 0)).thenReturn(new SitemapSource.Page(List.of("a & b/ž"), 1));
        String body = mvc.perform(get("/sitemap-users-0.xml")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(locations(parse(body))).containsExactly("https://example.test/u/a%20&%20b%2F%C5%BE");
        assertThat(body).contains("&amp;");
    }

    @Test
    void rejectsUnknownPagesAndFailsWholeIndexWhenAServiceFails() throws Exception {
        mvc.perform(get("/sitemap-bad-0.xml")).andExpect(status().isNotFound());
        mvc.perform(get("/sitemap-posts--1.xml")).andExpect(status().isNotFound());
        when(source.page(SitemapSource.Kind.POSTS, 5)).thenReturn(new SitemapSource.Page(List.of(), 1));
        mvc.perform(get("/sitemap-posts-5.xml")).andExpect(status().isNotFound());
        when(source.page(SitemapSource.Kind.POSTS, 0)).thenThrow(new ResourceAccessException("unavailable"));
        mvc.perform(get("/sitemap.xml")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void refusesOversizedIndex() throws Exception {
        when(source.page(SitemapSource.Kind.POSTS, 0)).thenReturn(new SitemapSource.Page(List.of("1"), 50_000));
        mvc.perform(get("/sitemap.xml")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void reusesSuccessfulXmlAndKeepsResponsesNoStore() throws Exception {
        when(source.page(SitemapSource.Kind.POSTS, 0)).thenReturn(new SitemapSource.Page(List.of("42"), 1));
        String first = mvc.perform(get("/sitemap-posts-0.xml")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(get("/sitemap-posts-0.xml")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().string(first));
        verify(source, times(1)).page(SitemapSource.Kind.POSTS, 0);
    }

    @Test
    void robotsAndInvalidIdentitiesNeverAccessCache() {
        var cache = mock(SitemapCache.class);
        var controller = new SitemapController(new OAuthProperties("https://example.test", "http://auth", "secret"), source, cache);
        assertThat(controller.robots().getBody()).contains("Sitemap: https://example.test/sitemap.xml");
        assertThatThrownBy(() -> controller.entries("unknown", 0))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThatThrownBy(() -> controller.entries("posts", -1))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        verifyNoInteractions(cache, source);
    }

    @Test
    void failuresAndOutOfRangePagesAreRetriedRatherThanCached() throws Exception {
        when(source.page(SitemapSource.Kind.POSTS, 0))
                .thenThrow(new ResourceAccessException("unavailable"))
                .thenReturn(new SitemapSource.Page(List.of("42"), 1));
        mvc.perform(get("/sitemap-posts-0.xml")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/sitemap-posts-0.xml")).andExpect(status().isOk());
        when(source.page(SitemapSource.Kind.POSTS, 1))
                .thenReturn(new SitemapSource.Page(List.of(), 1))
                .thenReturn(new SitemapSource.Page(List.of("43"), 2));
        mvc.perform(get("/sitemap-posts-1.xml")).andExpect(status().isNotFound());
        mvc.perform(get("/sitemap-posts-1.xml")).andExpect(status().isOk());
        verify(source, times(2)).page(SitemapSource.Kind.POSTS, 0);
        verify(source, times(2)).page(SitemapSource.Kind.POSTS, 1);
    }

    @Test
    void robotsLeavesPageRoutesAndPublicApiCrawlable() throws Exception {
        String body = mvc.perform(get("/robots.txt")).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("Sitemap: https://example.test/sitemap.xml", "Disallow: /oauth2/")
                .doesNotContain("Disallow: /api/", "Disallow: /profile", "Disallow: /admin");
        assertThat(locations(parse(mvc.perform(get("/sitemap-pages.xml")).andReturn().getResponse().getContentAsString())))
                .containsExactly("https://example.test/", "https://example.test/welcome/", "https://example.test/communities");
    }

    private static Document parse(String xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static List<String> locations(Document doc) {
        var nodes = doc.getElementsByTagNameNS("http://www.sitemaps.org/schemas/sitemap/0.9", "loc");
        return java.util.stream.IntStream.range(0, nodes.getLength()).mapToObj(i -> nodes.item(i).getTextContent()).toList();
    }
}
