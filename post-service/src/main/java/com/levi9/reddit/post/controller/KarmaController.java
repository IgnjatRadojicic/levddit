package com.levi9.reddit.post.controller;

import com.levi9.reddit.post.dto.KarmaDTO;
import com.levi9.reddit.post.service.KarmaQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Karma")
@RequiredArgsConstructor
public class KarmaController {
    private final KarmaQueryService karma;

    @GetMapping("/api/karma/{username}")
    @Operation(summary = "A user's karma: summed scores of their posts and comments that are not removed; "
            + "0 for an unknown user")
    public KarmaDTO getKarma(@PathVariable @Size(max = 30) String username) {
        return karma.getKarma(username);
    }
}
