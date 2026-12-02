package com.levi9.reddit.gateway.controller;

import com.levi9.reddit.gateway.security.AdminMaskingFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/** These resources deliberately live outside Spring's public static-resource directories. */
@RestController
class AdminUiController {
    private final Resource root;

    AdminUiController(ResourceLoader loader,
                      @Value("${app.admin-ui.location:classpath:/admin-ui/}") String location) {
        root = loader.getResource(location);
    }

    @GetMapping({"/admin", "/admin/", "/admin/{*path}"})
    ResponseEntity<Resource> get(HttpServletRequest request) throws IOException {
        // Defense in depth: never serve a resource without the filter's verified access token.
        if (!(request.getAttribute(AdminMaskingFilter.CHECKED_TOKEN) instanceof String)) {
            return ResponseEntity.notFound().build();
        }
        String uri = request.getRequestURI();
        String relative = uri.length() <= "/admin/".length() ? "" : uri.substring("/admin/".length());
        // Only the known SPA routes and Vite's flat asset names are accepted. Never resolve arbitrary paths.
        String file;
        if (relative.isEmpty() || relative.equals("users") || relative.equals("communities") || relative.equals("posts")) {
            file = "index.html";
        } else if (relative.matches("assets/[a-zA-Z0-9_-]+\\.(js|css|woff2?|png|svg)")) {
            file = relative;
        } else {
            return ResponseEntity.notFound().build();
        }
        Resource resource = root.createRelative(file);
        if (!resource.exists() || !resource.isReadable()) return ResponseEntity.notFound().build();
        MediaType type = MediaTypeFactory.getMediaType(file).orElse(MediaType.APPLICATION_OCTET_STREAM);
        // Session-specific access decisions must never be cached by a browser or shared CDN.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(type).body(resource);
    }
}
