package com.levi9.reddit.post.controller;

import com.levi9.reddit.post.repository.PostRepository;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public identifiers for the gateway's sitemap, without loading full records. */
@RestController
@RequiredArgsConstructor
public class SitemapController {
    private final PostRepository repository;

    @GetMapping("/api/posts/sitemap/entries")
    public SitemapPage sitemap(@RequestParam(defaultValue = "0") @Min(0) int page,
                               @RequestParam(defaultValue = "1000") @Min(1) @Max(1000) int size) {
        var pageResult = repository.findSitemapIds(PageRequest.of(page, size));
        return new SitemapPage(pageResult.getContent().stream().map(String::valueOf).toList(), pageResult.getTotalPages());
    }

    @GetMapping("/api/posts/sitemap/count")
    public SitemapCount count() {
        return new SitemapCount(repository.countSitemapEligible());
    }

    public record SitemapCount(long count) {}

    public record SitemapPage(List<String> entries, int totalPages) {}
}

