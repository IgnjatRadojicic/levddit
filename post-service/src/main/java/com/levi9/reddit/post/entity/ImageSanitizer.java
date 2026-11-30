package com.levi9.reddit.post.entity;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.Metadata;
import com.drew.metadata.MetadataException;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.levi9.reddit.post.exception.ImageDimensionsTooLargeException;
import com.levi9.reddit.post.exception.UnsupportedImageTypeException;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Writes an uploaded image again from its pixels, so nothing else in the file survives: no GPS position, camera
 * details, timestamps or embedded thumbnails (EXIF, XMP, PNG text chunks). Uploaded files are served publicly, and
 * phones put the place a photo was taken into it.
 *
 * <p>Phones often store a photo sideways and only note "rotate 90°" in the EXIF orientation tag. That tag goes
 * with the rest of the metadata, so the pixels are turned upright first; otherwise portrait photos show sideways.
 *
 * <p>Decoding is also the real format check: {@link ImageType#detect} only looks at the first bytes.
 */
final class ImageSanitizer {
    /**
     * Largest accepted image, counted in pixels (24 MP is 6000 x 4000). A small file can declare huge dimensions
     * (a "decompression bomb": a 5 MB PNG of 50000 x 50000 pixels needs about 10 GB once decoded), so the size in
     * the header is checked before any pixel is decoded.
     */
    static final long MAX_PIXELS = 24_000_000L;

    /** Visually lossless for photos while keeping files small; ImageIO's default is 0.75. */
    private static final float JPEG_QUALITY = 0.9f;

    private static final int UPRIGHT = 1;

    /** Pixel layouts the JPEG writer handles; anything else (alpha, CMYK, colour profiles) is redrawn as plain RGB. */
    private static final Set<Integer> JPEG_WRITABLE = Set.of(BufferedImage.TYPE_3BYTE_BGR, BufferedImage.TYPE_BYTE_GRAY);

    private ImageSanitizer() {
    }

    /**
     * @param position the image's place in the request, counted from 1, for error messages
     * @return the same picture, upright, in the same format, with no metadata
     * @throws UnsupportedImageTypeException    the file can't be decoded (truncated, corrupt, CMYK JPEG, ...)
     * @throws ImageDimensionsTooLargeException the image has more than {@link #MAX_PIXELS} pixels
     */
    static byte[] reencode(byte[] content, ImageType type, int position) {
        BufferedImage decoded = decode(content, type, position);
        BufferedImage upright = upright(decoded, orientationOf(content), type);
        return encode(upright, type);
    }

    private static BufferedImage decode(byte[] content, ImageType type, int position) {
        ImageReader reader = ImageIO.getImageReadersByFormatName(formatName(type)).next();
        // In memory, not ImageIO's default temp-file cache: the container's disk is not for user uploads.
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(content))) {
            reader.setInput(in, true, true); // ignoreMetadata: only the pixels are needed
            long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
            if (pixels > MAX_PIXELS) {
                throw new ImageDimensionsTooLargeException(position, MAX_PIXELS);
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

    /**
     * Applies the orientation to the pixels. Only copies the image when it has to: decoded photos are large, and
     * the service's heap is small.
     */
    private static BufferedImage upright(BufferedImage image, int orientation, ImageType type) {
        boolean writable = type == ImageType.PNG
                ? image.getType() != BufferedImage.TYPE_CUSTOM
                : JPEG_WRITABLE.contains(image.getType());
        if (orientation == UPRIGHT && writable) {
            return image;
        }
        int width = image.getWidth();
        int height = image.getHeight();
        boolean sideways = orientation >= 5; // 5 to 8 swap width and height
        int targetType = type == ImageType.JPEG ? BufferedImage.TYPE_3BYTE_BGR
                : image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage target = new BufferedImage(sideways ? height : width, sideways ? width : height, targetType);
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

    private static byte[] encode(BufferedImage image, ImageType type) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName(formatName(type)).next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (type == ImageType.JPEG) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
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
