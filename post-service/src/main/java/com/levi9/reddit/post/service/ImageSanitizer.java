package com.levi9.reddit.post.service;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.Metadata;
import com.drew.metadata.MetadataException;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.levi9.reddit.post.entity.ImageType;
import com.levi9.reddit.post.entity.ImageUpload;
import com.levi9.reddit.post.exception.ImageDimensionsTooLargeException;
import com.levi9.reddit.post.exception.UnsupportedImageTypeException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.SampleModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Semaphore;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.stereotype.Component;

/**
 * Writes an uploaded image again from its pixels, so nothing else in the file survives: no GPS position, camera
 * details, timestamps or embedded thumbnails (EXIF, XMP, PNG text chunks). Uploaded files are served publicly, and
 * phones put the place a photo was taken into it.
 *
 * <p>Phones often store a photo sideways and only note "rotate 90°" in the EXIF orientation tag. That tag goes
 * with the rest of the metadata, so the pixels are turned upright first; otherwise portrait photos show sideways.
 *
 * <p>Decoding is also the real format check: {@link ImageType#detect} only looks at the first bytes.
 *
 * <p>Decoding is the expensive part of creating a post, and any logged-in user can trigger it, so memory is bounded
 * twice: per image ({@link #MAX_PIXELS}, {@link #MAX_WORKING_BYTES}, checked from the header before decoding) and
 * across requests ({@link #MAX_CONCURRENT} images at a time). Callers run it only after the membership check.
 */
@Component
class ImageSanitizer {
    /**
     * Largest accepted image, counted in pixels (24 MP is 6000 x 4000). A small file can declare huge dimensions
     * (a 5 MB PNG of 50000 x 50000 pixels needs about 10 GB once decoded). Also bounds the CPU time per image.
     */
    static final long MAX_PIXELS = 24_000_000L;

    /**
     * Estimated pixel-buffer memory per image: decoded pixels, an upright or format-converted copy when needed,
     * and the preview buffer. The pixel cap alone is insufficient because a 16-bit RGBA PNG takes 8 bytes per
     * pixel. 150 MiB accommodates a rotated 24 MP photo with two 3-byte-per-pixel buffers plus a preview of at
     * most 960 x 960 pixels at 4 bytes per pixel. Encoded byte arrays, codec buffers and object overhead are
     * additional.
     */
    static final long MAX_WORKING_BYTES = 150L * 1024 * 1024;

    /**
     * Images processed at the same time, across all requests. With {@link #MAX_WORKING_BYTES} this keeps
     * estimated pixel-buffer memory under 300 MiB however many uploads arrive; further uploads wait their turn.
     */
    static final int MAX_CONCURRENT = 2;

    /** Visually lossless for photos while keeping files small; ImageIO's default is 0.75. */
    private static final float JPEG_QUALITY = 0.9f;

    private static final int UPRIGHT = 1;
    private static final int PREVIEW_MAX_DIMENSION = 960;
    private static final long PREVIEW_WORKING_BYTES = 4L * PREVIEW_MAX_DIMENSION * PREVIEW_MAX_DIMENSION;

    /** Pixel layouts the JPEG writer handles; anything else (alpha, colour profiles) is redrawn as plain RGB. */
    private static final Set<Integer> JPEG_WRITABLE = Set.of(BufferedImage.TYPE_3BYTE_BGR, BufferedImage.TYPE_BYTE_GRAY);

    // A bean is a singleton, so this one semaphore is shared by every request. Fair: uploads are served in order.
    private final Semaphore permits = new Semaphore(MAX_CONCURRENT, true);

    /**
     * @param uploads images that passed {@link ImageUpload#validate}
     * @return the same images, in the same order, re-encoded without metadata
     */
    List<SanitizedImage> sanitize(List<ImageUpload> uploads) {
        List<SanitizedImage> clean = new ArrayList<>(uploads.size());
        for (int i = 0; i < uploads.size(); i++) {
            ImageUpload upload = uploads.get(i);
            clean.add(process(upload.content(), upload.type(), i + 1));
        }
        return List.copyOf(clean);
    }

    /**
     * @param position the image's place in the request, counted from 1, for error messages
     * @return the same picture, upright, in the same format, with no metadata
     * @throws UnsupportedImageTypeException    the file can't be decoded (truncated, corrupt, CMYK JPEG, ...)
     * @throws ImageDimensionsTooLargeException too many pixels, or too much memory to decode
     */
    byte[] reencode(byte[] content, ImageType type, int position) {
        return process(content, type, position).original();
    }

    /** The original and preview share one guarded decode and orientation pass. */
    SanitizedImage process(byte[] content, ImageType type, int position) {
        acquirePermit();
        try {
            int orientation = orientationOf(content);
            BufferedImage decoded = decode(content, type, orientation, position);
            BufferedImage image = upright(decoded, orientation, type);
            byte[] original = encode(image, type, JPEG_QUALITY);
            byte[] preview = encode(preview(image, type), type, 0.8f);
            return new SanitizedImage(original, preview, type);
        } finally {
            permits.release();
        }
    }

    private static BufferedImage preview(BufferedImage image, ImageType type) {
        double scale = Math.min(1.0, (double) PREVIEW_MAX_DIMENSION / Math.max(image.getWidth(), image.getHeight()));
        if (scale == 1.0) return image;
        int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight() * scale));
        BufferedImage resized = new BufferedImage(width, height, targetType(type, image.getColorModel().hasAlpha()));
        Graphics2D graphics = resized.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(image, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return resized;
    }

    private void acquirePermit() {
        try {
            permits.acquire();
        } catch (InterruptedException e) {
            // Only happens when the server shuts down: a fault, not the client's doing.
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting to process an image", e);
        }
    }

    private static BufferedImage decode(byte[] content, ImageType type, int orientation, int position) {
        ImageReader reader = ImageIO.getImageReadersByFormatName(formatName(type)).next();
        // In memory, not ImageIO's default temp-file cache: the container's disk is not for user uploads.
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(content))) {
            reader.setInput(in, true, true); // ignoreMetadata: only the pixels are needed
            // Everything here is read from the header; no pixel is decoded until reader.read below.
            long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
            ImageTypeSpecifier decodedAs = reader.getImageTypes(0).next(); // what read(0) will produce
            if (pixels > MAX_PIXELS || workingBytes(pixels, decodedAs, orientation, type) + PREVIEW_WORKING_BYTES > MAX_WORKING_BYTES) {
                throw new ImageDimensionsTooLargeException(position);
            }
            return reader.read(0);
        } catch (ImageDimensionsTooLargeException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // A client can send any bytes after a valid header; the decoders fail with both kinds of exception.
            throw new UnsupportedImageTypeException(position);
        } finally {
            reader.dispose();
        }
    }

    /** Bytes for the decoded pixels, plus the copy {@link #upright} makes when it needs one. */
    private static long workingBytes(long pixels, ImageTypeSpecifier decodedAs, int orientation, ImageType type) {
        SampleModel layout = decodedAs.getSampleModel();
        // Rounds up to a byte, so 1-bit images count as 8-bit: an overestimate, which is the safe side.
        long decodedPerPixel = Math.max(1,
                (long) layout.getNumDataElements() * DataBuffer.getDataTypeSize(layout.getDataType()) / 8);
        long copyPerPixel = needsCopy(decodedAs.getBufferedImageType(), orientation, type)
                ? bytesPerPixel(targetType(type, decodedAs.getColorModel().hasAlpha()))
                : 0;
        return pixels * (decodedPerPixel + copyPerPixel);
    }

    /**
     * The EXIF orientation (1 to 8), or upright when the file has none or it can't be read. Best effort on
     * purpose: a broken tag only means the photo may show rotated, never that the upload fails.
     */
    private static int orientationOf(byte[] content) {
        try {
            Metadata metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(content), content.length);
            ExifIFD0Directory exif = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
            if (exif == null || !exif.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) {
                return UPRIGHT;
            }
            int orientation = exif.getInt(ExifIFD0Directory.TAG_ORIENTATION);
            return orientation >= 1 && orientation <= 8 ? orientation : UPRIGHT;
        } catch (ImageProcessingException | IOException | MetadataException | RuntimeException e) {
            return UPRIGHT;
        }
    }

    /** A copy is made only when the image must turn, or the writer can't take its pixel layout as is. */
    private static boolean needsCopy(int bufferedImageType, int orientation, ImageType type) {
        boolean writable = type == ImageType.PNG
                ? bufferedImageType != BufferedImage.TYPE_CUSTOM
                : JPEG_WRITABLE.contains(bufferedImageType);
        return orientation != UPRIGHT || !writable;
    }

    private static int targetType(ImageType type, boolean hasAlpha) {
        if (type == ImageType.JPEG) {
            return BufferedImage.TYPE_3BYTE_BGR;
        }
        return hasAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
    }

    private static int bytesPerPixel(int targetType) {
        return targetType == BufferedImage.TYPE_3BYTE_BGR ? 3 : 4;
    }

    /** Applies the orientation to the pixels, copying only when {@link #needsCopy} says so. */
    private static BufferedImage upright(BufferedImage image, int orientation, ImageType type) {
        if (!needsCopy(image.getType(), orientation, type)) {
            return image;
        }
        int width = image.getWidth();
        int height = image.getHeight();
        boolean sideways = orientation >= 5; // 5 to 8 swap width and height
        BufferedImage target = new BufferedImage(sideways ? height : width, sideways ? width : height,
                targetType(type, image.getColorModel().hasAlpha()));
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.drawImage(image, transform(orientation, width, height), null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    /**
     * Maps a stored pixel (x, y) to where it is displayed, for an image stored {@code w} wide and {@code h} high.
     * The values and their meaning are fixed by the EXIF standard.
     */
    private static AffineTransform transform(int orientation, int w, int h) {
        // new AffineTransform(m00, m10, m01, m11, m02, m12): x' = m00*x + m01*y + m02, y' = m10*x + m11*y + m12
        return switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);   // mirrored left to right
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);  // upside down
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);   // mirrored top to bottom
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);    // mirrored along the main diagonal
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);   // needs a quarter turn clockwise
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);  // mirrored along the other diagonal
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);   // needs a quarter turn anticlockwise
            default -> new AffineTransform();                   // 1: already upright
        };
    }

    private static byte[] encode(BufferedImage image, ImageType type, float quality) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName(formatName(type)).next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (type == ImageType.JPEG) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(quality);
            }
            // No metadata passed: the writer adds only the minimal header its format needs.
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            // Writing decoded pixels to memory can't fail because of the client: a fault, so a 500.
            throw new UncheckedIOException("Could not encode a decoded " + type + " image", e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static String formatName(ImageType type) {
        return switch (type) {
            case JPEG -> "jpeg";
            case PNG -> "png";
        };
    }
}
