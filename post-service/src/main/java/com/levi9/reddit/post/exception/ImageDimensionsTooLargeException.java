package com.levi9.reddit.post.exception;

/** One image has more pixels than the service will decode, whatever its file size. */
public final class ImageDimensionsTooLargeException extends ValidationException {
    public ImageDimensionsTooLargeException(int position, long maxPixels) {
        super(ErrorType.IMAGE_DIMENSIONS_TOO_LARGE,
                "Image " + position + " has more than " + (maxPixels / 1_000_000) + " megapixels");
    }
}
