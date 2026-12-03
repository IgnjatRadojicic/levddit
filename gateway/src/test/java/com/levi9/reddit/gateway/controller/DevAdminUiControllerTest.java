package com.levi9.reddit.gateway.controller;

import com.levi9.reddit.gateway.security.AdminMaskingFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class DevAdminUiControllerTest {
    @TempDir Path directory;

    @Test
    void locatesProjectFromRootModuleOrNestedWorkingDirectoryBeforeBuild() throws Exception {
        Path frontend = Files.createDirectories(directory.resolve("frontend"));
        Path gateway = Files.createDirectories(directory.resolve("gateway"));
        Path nested = Files.createDirectories(gateway.resolve("src/main"));
        Files.createFile(frontend.resolve("package.json"));
        Files.createFile(gateway.resolve("pom.xml"));

        var locations = new java.util.ArrayList<String>();
        for (Path workingDirectory : new Path[]{directory, gateway, nested}) {
            String location = DevAdminUiController.resolveLocation("", workingDirectory);
            assertThat(location).endsWith("/frontend/dist-admin/");
            locations.add(location);
        }
        Files.createDirectories(frontend.resolve("dist-admin"));
        Files.writeString(frontend.resolve("dist-admin/index.html"), "admin");
        for (String location : locations) {
            var root = new DefaultResourceLoader().getResource(location);
            assertThat(root.createRelative("index.html").exists()).isTrue();
        }
    }

    @Test
    void explicitLocationOverridesProjectDiscovery() {
        assertThat(DevAdminUiController.resolveLocation("file:/opt/admin-ui/", directory))
                .isEqualTo("file:/opt/admin-ui/");
    }

    @Test
    void missingProjectHasActionableError() {
        assertThatIllegalStateException().isThrownBy(() -> DevAdminUiController.resolveLocation("", directory))
                .withMessageContaining("ADMIN_UI_LOCATION").withMessageContaining("npm run build");
    }

    @Test
    void servesOnlyAllowlistedFilesWithVerifiedAdminCheck() throws Exception {
        Files.createDirectories(directory.resolve("assets"));
        Files.writeString(directory.resolve("index.html"), "<script src=\"/admin-app/assets/test.js\"></script>");
        Files.writeString(directory.resolve("assets/test.js"), "test");
        var controller = new DevAdminUiController(new DefaultResourceLoader(), directory.toUri().toString());
        for (String path : new String[]{"/admin-app/", "/admin-app/users", "/admin-app/assets/test.js"}) {
            var request = new MockHttpServletRequest("GET", path);
            assertThat(controller.get(request).getStatusCode().value()).isEqualTo(404);
            request.setAttribute(AdminMaskingFilter.CHECKED_TOKEN, "verified");
            var result = controller.get(request);
            assertThat(result.getStatusCode().value()).isEqualTo(200);
            assertThat(result.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
            assertThat(result.getBody().exists()).isTrue();
        }
        for (String path : new String[]{"/admin-app/unknown", "/admin-app/assets/missing.js", "/admin-app/assets/test.js.map", "/admin-app/../index.html"}) {
            var request = new MockHttpServletRequest("GET", path);
            request.setAttribute(AdminMaskingFilter.CHECKED_TOKEN, "verified");
            assertThat(controller.get(request).getStatusCode().value()).isEqualTo(404);
        }
    }
}
