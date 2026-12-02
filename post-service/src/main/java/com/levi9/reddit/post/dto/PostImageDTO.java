package com.levi9.reddit.post.dto;

/**
 * One image of a post.
 *
 * @param url relative URL of the image file ({@code /api/posts/{postId}/images/{id}}), served by post-service
 *            itself so the bucket stays private; use it directly as an {@code <img src>}
 * @param previewUrl feed-sized image URL, serving the original for older uploads without a preview
 */
public record PostImageDTO(Long id, String url, String previewUrl) {
}
