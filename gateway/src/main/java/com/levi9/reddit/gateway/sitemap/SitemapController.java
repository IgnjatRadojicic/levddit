package com.levi9.reddit.gateway.sitemap;

import com.levi9.reddit.gateway.security.OAuthProperties;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriUtils;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

/** Public crawler documents use the configured canonical origin, never a request's Host header. */
@RestController
class SitemapController {
    private static final String NS = "http://www.sitemaps.org/schemas/sitemap/0.9";
    private static final int MAX_SITEMAPS = 50_000;
    private final String origin;
    private final SitemapSource source;
    private final SitemapCache cache;

    SitemapController(OAuthProperties oauth, SitemapSource source, SitemapCache cache) {
        this.origin = oauth.publicUrl().replaceAll("/+$", "");
        this.source = source;
        this.cache = cache;
    }

    @GetMapping(value = "/robots.txt", produces = MediaType.TEXT_PLAIN_VALUE)
    ResponseEntity<String> robots() {
        // Keep page routes crawlable so crawlers can read their noindex directives, and leave public APIs
        // accessible for rendering the React app. The entries here are protocol/tool endpoints only.
        String body = "User-agent: *\nDisallow: /oauth2/\nDisallow: /login/\nDisallow: /logout\n"
                + "Disallow: /connect/\nDisallow: /swagger-ui\nDisallow: /v3/api-docs\nDisallow: /api-docs/\n"
                + "\nSitemap: " + origin + "/sitemap.xml\n";
        return response(MediaType.TEXT_PLAIN, body);
    }

    @GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    ResponseEntity<String> index() {
        return response(MediaType.APPLICATION_XML, cache.get("index", this::generateIndex));
    }

    private String generateIndex() {
        List<String> locations = new ArrayList<>();
        locations.add(origin + "/sitemap-pages.xml");
        for (SitemapSource.Kind kind : SitemapSource.Kind.values()) {
            long count = source.count(kind);
            // Division before rounding avoids overflowing on very large counts.
            long totalPages = count / SitemapSource.PAGE_SIZE + (count % SitemapSource.PAGE_SIZE == 0 ? 0 : 1);
            if ((long) locations.size() + totalPages > MAX_SITEMAPS) {
                throw new RestClientException("Sitemap index exceeds its maximum size");
            }
            for (int i = 0; i < totalPages; i++) {
                locations.add(origin + "/sitemap-" + kind.path + "-" + i + ".xml");
            }
        }
        return xml("sitemapindex", "sitemap", locations);
    }

    @GetMapping(value = "/sitemap-pages.xml", produces = MediaType.APPLICATION_XML_VALUE)
    ResponseEntity<String> pages() {
        return response(MediaType.APPLICATION_XML, cache.get("pages", () ->
                xml("urlset", "url", List.of(origin + "/", origin + "/welcome/", origin + "/communities"))));
    }

    @GetMapping(value = "/sitemap-{type}-{page}.xml", produces = MediaType.APPLICATION_XML_VALUE)
    ResponseEntity<String> entries(@PathVariable String type, @PathVariable int page) {
        SitemapSource.Kind kind = switch (type) {
            case "posts" -> SitemapSource.Kind.POSTS;
            case "communities" -> SitemapSource.Kind.COMMUNITIES;
            case "users" -> SitemapSource.Kind.USERS;
            default -> throw new ResponseStatusException(NOT_FOUND);
        };
        if (page < 0) throw new ResponseStatusException(NOT_FOUND);
        return response(MediaType.APPLICATION_XML, cache.get(kind.path + ":" + page, () -> generateEntries(kind, page)));
    }

    private String generateEntries(SitemapSource.Kind kind, int page) {
        SitemapSource.Page result = source.page(kind, page);
        if (page >= result.totalPages() || result.entries().isEmpty()) throw new ResponseStatusException(NOT_FOUND);
        List<String> locations = result.entries().stream()
                .map(entry -> origin + kind.urlPrefix + UriUtils.encodePathSegment(entry, StandardCharsets.UTF_8))
                .toList();
        return xml("urlset", "url", locations);
    }

    @ExceptionHandler(RestClientException.class)
    ResponseEntity<Void> serviceUnavailable() {
        return ResponseEntity.status(SERVICE_UNAVAILABLE).cacheControl(CacheControl.noStore()).build();
    }

    private static ResponseEntity<String> response(MediaType type, String body) {
        // The gateway issues CSRF cookies on requests; shared caches must not replay those responses.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(type).body(body);
    }

    private static String xml(String root, String item, List<String> locations) {
        try {
            StringWriter output = new StringWriter();
            XMLStreamWriter writer = XMLOutputFactory.newFactory().createXMLStreamWriter(output);
            writer.writeStartDocument("UTF-8", "1.0");
            writer.writeStartElement(root);
            writer.writeDefaultNamespace(NS);
            for (String location : locations) {
                writer.writeStartElement(item);
                writer.writeStartElement("loc");
                writer.writeCharacters(location);
                writer.writeEndElement();
                writer.writeEndElement();
            }
            writer.writeEndElement();
            writer.writeEndDocument();
            writer.close();
            return output.toString();
        } catch (XMLStreamException e) {
            throw new IllegalStateException("Could not produce sitemap XML", e);
        }
    }
}
