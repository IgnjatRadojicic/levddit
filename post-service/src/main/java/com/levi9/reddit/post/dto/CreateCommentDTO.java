package com.levi9.reddit.post.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateCommentDTO(@NotBlank @Size(max = PostLimits.CONTENT_MAX) String content) {}
