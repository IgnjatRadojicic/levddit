package com.levi9.reddit.post.exception;

/**
 * One image is too big to decode: more pixels than allowed, or its decoded pixels would need too much memory
 * (16-bit images take more per pixel). Decided from the file's header, whatever the file's size.
 */
public final class ImageDimensionsTooLargeException extends ValidationException {
    public ImageDimensionsTooLargeException(int position) {
        super(ErrorType.IMAGE_DIMENSIONS_TOO_LARGE, "Image " + position + " has too many pixels to process");
    }
}
