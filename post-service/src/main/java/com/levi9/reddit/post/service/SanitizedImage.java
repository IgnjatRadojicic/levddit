package com.levi9.reddit.post.service;

import com.levi9.reddit.post.entity.ImageType;
import java.util.Objects;

/** An image and its preview, both re-encoded without metadata. */
record SanitizedImage(byte[] original, byte[] preview, ImageType type) {
    SanitizedImage {
        Objects.requireNonNull(original, "original");
        Objects.requireNonNull(preview, "preview");
        Objects.requireNonNull(type, "type");
    }
}
