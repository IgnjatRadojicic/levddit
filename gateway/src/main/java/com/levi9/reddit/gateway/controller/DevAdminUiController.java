package com.levi9.reddit.gateway.controller;

import com.levi9.reddit.gateway.security.AdminMaskingFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Local development only: CloudFront is absent, so the gateway protects the built files itself. */
@Profile("dev")
@RestController
class DevAdminUiController {
    private final Resource root;

    DevAdminUiController(ResourceLoader loader, @Value("${app.admin-ui.location}") String location) {
        root = loader.getResource(resolveLocation(location, Path.of("").toAbsolutePath()));
    }

    /** Find the checkout even when an IDE starts the gateway from the repository or a module directory. */
    static String resolveLocation(String location, Path workingDirectory) {
        if (location != null && !location.isBlank()) return location;
        for (Path candidate = workingDirectory.toAbsolutePath().normalize(); candidate != null; candidate = candidate.getParent()) {
            if (Files.isRegularFile(candidate.resolve("frontend/package.json"))
                    && Files.isRegularFile(candidate.resolve("gateway/pom.xml"))) {
                String uri = candidate.resolve("frontend/dist-admin").toUri().toString();
                // Resource.createRelative needs a directory URI even before the frontend has been built.
                return uri.endsWith("/") ? uri : uri + "/";
            }
        }
        throw new IllegalStateException("Cannot locate the project for the admin UI. Start the gateway from the project "
                + "directory or set ADMIN_UI_LOCATION; build the frontend with APP_PUBLIC_URL=http://localhost:3000 npm run build.");
    }

    @GetMapping({"/admin-app", "/admin-app/", "/admin-app/{*path}"})
    ResponseEntity<Resource> get(HttpServletRequest request) throws IOException {
        if (!(request.getAttribute(AdminMaskingFilter.CHECKED_TOKEN) instanceof String)) return ResponseEntity.notFound().build();
        String uri = request.getRequestURI();
        String relative = uri.length() <= "/admin-app/".length() ? "" : uri.substring("/admin-app/".length());
        String file;
        if (relative.isEmpty() || relative.equals("index.html") || relative.equals("users")
                || relative.equals("communities") || relative.equals("posts")) file = "index.html";
        else if (relative.matches("assets/[a-zA-Z0-9_-]+\\.(js|css|woff2?|png|svg)")) file = relative;
        else return ResponseEntity.notFound().build();
        Resource resource = root.createRelative(file);
        if (!resource.exists() || !resource.isReadable()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaTypeFactory.getMediaType(file).orElse(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM))
                .body(resource);
    }
}
